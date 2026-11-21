package com.businessplatform.inventory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.businessplatform.PlatformIntegrationTest;
import com.businessplatform.inventory.domain.MarginRules;
import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

class MarginApiTests extends PlatformIntegrationTest {

    @Test
    void thinMarginsComeFirstWithAPriceThatFixesThem() throws Exception {
        var owner = registerBusiness();
        var oil = product(owner, "Aceite Primor", 950, 10_000, 9_000);
        product(owner, "Galletas Soda", 100, 10_000, 500);
        var sugar = product(owner, "Azúcar rubia", 400, 10_000, 4_200);

        var thin = margins(owner, 20)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].name").value("Azúcar rubia"))
                .andExpect(jsonPath("$.items[0].marginPercent").value(-5))
                .andExpect(jsonPath("$.items[0].suggestedPriceCents").value(530))
                .andExpect(jsonPath("$.items[1].name").value("Aceite Primor"))
                .andExpect(jsonPath("$.items[1].marginPercent").value(5))
                .andReturn().getResponse().getContentAsString();

        var presentation = JsonPath.<String>read(thin, "$.items[0].presentationId");
        price(owner, sugar, presentation, 400, 530).andExpect(status().isNoContent());
        price(owner, sugar, presentation, 400, 600).andExpect(status().isConflict());
        margins(owner, 20).andExpect(jsonPath("$.items.length()").value(1)).andExpect(jsonPath("$.items[0].productId").value(oil));

        margins(owner, 20, worker(owner, "CASHIER")).andExpect(status().isForbidden());
        price(owner, oil, presentation, 950, 1_200, worker(owner, "CASHIER")).andExpect(status().isForbidden());
    }

    @Test
    void marginsAreRoundedTheHonestWay() {
        assertThat(MarginRules.marginPercent(1_000, 801)).isEqualTo(19);
        assertThat(MarginRules.marginPercent(400, 420)).isEqualTo(-5);
        assertThat(MarginRules.suggestedPrice(420, 20)).isEqualTo(530);
        assertThat(MarginRules.suggestedPrice(800, 20)).isEqualTo(1_000);
    }

    private ResultActions margins(Owner owner, int target) throws Exception {
        return margins(owner, target, owner.session());
    }

    private ResultActions margins(Owner owner, int target, Cookie session) throws Exception {
        return mvc.perform(get("/api/v1/businesses/{id}/branches/{b}/thin-margins", owner.businessId(), branch(owner)).param("target", String.valueOf(target)).cookie(session));
    }

    private ResultActions price(Owner owner, String productId, String presentationId, long seen, long next) throws Exception {
        return price(owner, productId, presentationId, seen, next, owner.session());
    }

    private ResultActions price(Owner owner, String productId, String presentationId, long seen, long next, Cookie session)
            throws Exception {
        return mvc.perform(signed(put("/api/v1/businesses/{id}/products/{p}/presentations/{pr}/price", owner.businessId(), productId, presentationId), session)
                .content("{\"seenPriceCents\":%d,\"newPriceCents\":%d}".formatted(seen, next)));
    }

    private String product(Owner owner, String name, long priceCents, long quantity, long costCents) throws Exception {
        var created = mvc.perform(signed(post("/api/v1/businesses/{id}/products", owner.businessId()), owner.session())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content("""
                                {"kind":"PRODUCT","name":"%s","unit":"UNIT","tracking":"NONE","requiresPrescription":false,
                                 "presentations":[{"name":"Unidad","factor":1000,"priceCents":%d}]}
                                """.formatted(name, priceCents)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        var id = JsonPath.<String>read(created, "$.id");
        mvc.perform(signed(post("/api/v1/businesses/{id}/stock-movements", owner.businessId()), owner.session())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content("{\"productId\":\"%s\",\"branchId\":\"%s\",\"action\":\"OPENING\",\"quantity\":%d,\"totalCostCents\":%d}".formatted(id, branch(owner), quantity, costCents)))
                .andExpect(status().isCreated());
        return id;
    }
}
