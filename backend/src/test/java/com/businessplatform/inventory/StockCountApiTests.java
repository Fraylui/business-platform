package com.businessplatform.inventory;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.businessplatform.PlatformIntegrationTest;
import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

class StockCountApiTests extends PlatformIntegrationTest {

    private record Item(String id, String presentationId) {}

    @Test
    void aGuidedCountAppliesOnlyWhatWasMissingOrFoundEvenWithSalesMeanwhile() throws Exception {
        var owner = registerBusiness();
        var rice = item(owner, "Arroz Costeño", 10_000, 3_500);
        var milk = item(owner, "Leche Gloria", 10_000, 3_000);
        var cashier = worker(owner, "CASHIER");

        mvc.perform(signed(post("/api/v1/businesses/{id}/stock-counts", owner.businessId()), cashier).content("{\"branchId\":\"%s\"}".formatted(branch(owner))))
                .andExpect(status().isForbidden());
        var started = mvc.perform(signed(post("/api/v1/businesses/{id}/stock-counts", owner.businessId()), owner.session())
                        .content("{\"branchId\":\"%s\",\"name\":\"Estante de abarrotes\"}".formatted(branch(owner))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("OPEN"))
                .andExpect(jsonPath("$.pendingTotal").value(2))
                .andReturn().getResponse().getContentAsString();
        var countId = JsonPath.<String>read(started, "$.id");
        mvc.perform(signed(post("/api/v1/businesses/{id}/stock-counts", owner.businessId()), owner.session()).content("{\"branchId\":\"%s\"}".formatted(branch(owner))))
                .andExpect(status().isConflict());

        // The cashier counts blind: never sees what the system expects.
        count(owner, cashier, countId, rice, 7_000)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lines[0].counted").value(7_000))
                .andExpect(jsonPath("$.lines[0].expected").doesNotExist())
                .andExpect(jsonPath("$.mayConfirm").value(false));
        // One rice is sold after it was counted: that is not a loss.
        sell(owner, rice, 1_000);
        count(owner, owner.session(), countId, milk, 12_000).andExpect(status().isOk());
        mvc.perform(get("/api/v1/businesses/{id}/stock-counts/{c}/pending", owner.businessId(), countId).param("q", "arroz").cookie(cashier))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
        mvc.perform(signed(put("/api/v1/businesses/{id}/stock-counts/{c}/lines", owner.businessId(), countId), cashier)
                        .content("{\"productId\":\"%s\"}".formatted(rice.id())))
                .andExpect(status().isBadRequest());
        count(owner, cashier, countId, rice, 9_223_372_036_854_775_807L).andExpect(status().isBadRequest());

        mvc.perform(get("/api/v1/businesses/{id}/branches/{b}/stock-counts/open", owner.businessId(), branch(owner)).cookie(owner.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pendingTotal").value(0))
                .andExpect(jsonPath("$.missingValueCents").value(1_050))
                .andExpect(jsonPath("$.foundValueCents").value(600))
                .andExpect(jsonPath("$.mayConfirm").value(true));

        var review = mvc.perform(get("/api/v1/businesses/{id}/stock-counts/{c}", owner.businessId(), countId).cookie(owner.session()))
                .andReturn().getResponse().getContentAsString();
        var reviewed = "{\"reviewedLines\":2,\"reviewedUntil\":\"%s\"}".formatted(latest(review));
        mvc.perform(signed(post("/api/v1/businesses/{id}/stock-counts/{c}/confirmation", owner.businessId(), countId), owner.session())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content("{\"reviewedLines\":1,\"reviewedUntil\":\"%s\"}".formatted(latest(review))))
                .andExpect(status().isConflict());
        mvc.perform(signed(post("/api/v1/businesses/{id}/stock-counts/{c}/confirmation", owner.businessId(), countId), cashier)
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content(reviewed))
                .andExpect(status().isForbidden());
        var key = UUID.randomUUID().toString();
        for (var attempt = 0; attempt < 2; attempt++) {
            mvc.perform(signed(post("/api/v1/businesses/{id}/stock-counts/{c}/confirmation", owner.businessId(), countId), owner.session())
                            .header("Idempotency-Key", key)
                            .content(reviewed))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.adjusted").value(2));
        }

        stockOf(owner, rice).andExpect(jsonPath("$.stock").value(6_000));
        stockOf(owner, milk).andExpect(jsonPath("$.stock").value(12_000));
        count(owner, owner.session(), countId, rice, 1_000).andExpect(status().isConflict());
        mvc.perform(get("/api/v1/businesses/{id}/branches/{b}/stock-counts/open", owner.businessId(), branch(owner)).cookie(owner.session()))
                .andExpect(status().isNoContent());
    }

    @Test
    void aCancelledCountChangesNothing() throws Exception {
        var owner = registerBusiness();
        var rice = item(owner, "Arroz Costeño", 10_000, 3_500);
        var started = mvc.perform(signed(post("/api/v1/businesses/{id}/stock-counts", owner.businessId()), owner.session())
                        .content("{\"branchId\":\"%s\"}".formatted(branch(owner))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        var countId = JsonPath.<String>read(started, "$.id");
        count(owner, owner.session(), countId, rice, 2_000).andExpect(status().isOk());

        mvc.perform(signed(post("/api/v1/businesses/{id}/stock-counts/{c}/cancellation", owner.businessId(), countId), owner.session()))
                .andExpect(status().isNoContent());

        stockOf(owner, rice).andExpect(jsonPath("$.stock").value(10_000));
    }

    /** The time of the latest line the manager saw, as the server wrote it. */
    private static String latest(String count) {
        return JsonPath.<List<String>>read(count, "$.lines[*].countedAt").stream().max(String::compareTo).orElseThrow();
    }

    private ResultActions count(Owner owner, Cookie session, String countId, Item item, long quantity) throws Exception {
        return mvc.perform(signed(put("/api/v1/businesses/{id}/stock-counts/{c}/lines", owner.businessId(), countId), session)
                .content("{\"productId\":\"%s\",\"quantity\":%d}".formatted(item.id(), quantity)));
    }

    private ResultActions stockOf(Owner owner, Item item) throws Exception {
        return mvc.perform(get("/api/v1/businesses/{id}/products/{p}", owner.businessId(), item.id()).cookie(owner.session())).andExpect(status().isOk());
    }

    private void sell(Owner owner, Item item, long quantity) throws Exception {
        mvc.perform(signed(post("/api/v1/businesses/{id}/sales", owner.businessId()), owner.session())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content("{\"branchId\":\"%s\",\"payment\":{\"method\":\"CASH\"},\"lines\":[{\"productId\":\"%s\",\"presentationId\":\"%s\",\"quantity\":%d,\"seenPriceCents\":500}]}"
                                .formatted(branch(owner), item.id(), item.presentationId(), quantity)))
                .andExpect(status().isCreated());
    }

    private Item item(Owner owner, String name, long quantity, long costCents) throws Exception {
        var created = mvc.perform(signed(post("/api/v1/businesses/{id}/products", owner.businessId()), owner.session())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content("""
                                {"kind":"PRODUCT","name":"%s","unit":"UNIT","tracking":"NONE","requiresPrescription":false,
                                 "presentations":[{"name":"Unidad","factor":1000,"priceCents":500}]}
                                """.formatted(name)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        var id = JsonPath.<String>read(created, "$.id");
        mvc.perform(signed(post("/api/v1/businesses/{id}/stock-movements", owner.businessId()), owner.session())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content("{\"productId\":\"%s\",\"branchId\":\"%s\",\"action\":\"OPENING\",\"quantity\":%d,\"totalCostCents\":%d}".formatted(id, branch(owner), quantity, costCents)))
                .andExpect(status().isCreated());
        var detail = mvc.perform(get("/api/v1/businesses/{id}/products/{p}", owner.businessId(), id).cookie(owner.session()))
                .andReturn().getResponse().getContentAsString();
        return new Item(id, JsonPath.read(detail, "$.presentations[0].id"));
    }
}
