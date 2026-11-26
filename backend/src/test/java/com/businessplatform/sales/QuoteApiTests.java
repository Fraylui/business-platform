package com.businessplatform.sales;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.businessplatform.PlatformIntegrationTest;
import com.businessplatform.tenancy.TenancyService;
import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;

/** A quote offers prices without taking stock, and turns into one sale at most. */
class QuoteApiTests extends PlatformIntegrationTest {

    private static final String CASH = "{\"method\":\"CASH\"}";

    @Autowired
    TenancyService tenancy;

    private record Item(String id, String presentationId) {

        String line(long units, long seenPriceCents) {
            return "{\"productId\":\"%s\",\"presentationId\":\"%s\",\"quantity\":%d,\"seenPriceCents\":%d}".formatted(id, presentationId, units * 1000, seenPriceCents);
        }
    }

    @Test
    void createQuoteNumbersFromOne() throws Exception {
        var owner = enabledBusiness();
        var nails = stocked(owner, "Clavos", 500);
        tiers(owner, nails, "[{\"minQuantity\":12,\"priceCents\":450}]");

        quote(owner, owner.session(), nails.line(12, 450))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value("P-000001"))
                .andExpect(jsonPath("$.status").value("OPEN"))
                .andExpect(jsonPath("$.totalCents").value(5400))
                .andExpect(jsonPath("$.lines[0].unitPriceCents").value(450))
                .andExpect(jsonPath("$.lines[0].normalPriceCents").value(500))
                .andExpect(jsonPath("$.lines[0].priceSource").value("QUANTITY"));
        quote(owner, owner.session(), nails.line(1, 500)).andExpect(jsonPath("$.code").value("P-000002"));
        mvc.perform(get("/api/v1/businesses/{b}/quotes", owner.businessId()).param("q", "1").cookie(owner.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].code").value("P-000001"));
        mvc.perform(get("/api/v1/businesses/{b}/quotes", owner.businessId()).param("q", "rosa").cookie(owner.session()))
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].customerName").value("Rosa"));
    }

    @Test
    void quoteDoesNotTouchStock() throws Exception {
        var owner = enabledBusiness();
        var nails = stocked(owner, "Clavos", 500);

        quote(owner, owner.session(), nails.line(12, 500)).andExpect(status().isCreated());

        var movements = tenancy.open(owner.businessId()).jdbc()
                .queryForObject("SELECT count(*) FROM stock_movement WHERE product_id = ?::uuid", Long.class, nails.id());
        assertThat(movements).isEqualTo(1);
    }

    @Test
    void convertQuoteChargesQuotedPrice() throws Exception {
        var owner = enabledBusiness();
        var nails = stocked(owner, "Clavos", 500);
        tiers(owner, nails, "[{\"minQuantity\":12,\"priceCents\":450}]");
        var quoteId = id(quote(owner, owner.session(), nails.line(12, 450)));
        tiers(owner, nails, "[]");

        var saleId = id(sell(owner, quoteId, nails.line(12, 450))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.totalCents").value(5400))
                .andExpect(jsonPath("$.lines[0].priceSource").value("QUOTE"))
                .andExpect(jsonPath("$.lines[0].normalPriceCents").value(500)));
        mvc.perform(get("/api/v1/businesses/{b}/quotes/{q}", owner.businessId(), quoteId).cookie(owner.session()))
                .andExpect(jsonPath("$.status").value("CONVERTED"))
                .andExpect(jsonPath("$.saleId").value(saleId));
    }

    @Test
    void quoteConvertsOnlyOnce() throws Exception {
        var owner = enabledBusiness();
        var nails = stocked(owner, "Clavos", 500);
        var quoteId = id(quote(owner, owner.session(), nails.line(2, 500)));

        sell(owner, quoteId, nails.line(2, 500)).andExpect(status().isCreated());
        sell(owner, quoteId, nails.line(2, 500))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("QUOTE_NOT_OPEN"));
    }

    @Test
    void voidedQuoteCannotConvert() throws Exception {
        var owner = enabledBusiness();
        var nails = stocked(owner, "Clavos", 500);
        var quoteId = id(quote(owner, owner.session(), nails.line(2, 500)));

        mvc.perform(signed(post("/api/v1/businesses/{b}/quotes/{q}/void", owner.businessId(), quoteId), owner.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("VOIDED"));
        sell(owner, quoteId, nails.line(2, 500))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("QUOTE_NOT_OPEN"));
    }

    @Test
    void expiredQuoteSellsAtTodayPrice() throws Exception {
        var owner = enabledBusiness();
        var nails = stocked(owner, "Clavos", 500);
        tiers(owner, nails, "[{\"minQuantity\":12,\"priceCents\":450}]");
        var quoteId = id(quote(owner, owner.session(), nails.line(12, 450)));
        tiers(owner, nails, "[]");
        tenancy.open(owner.businessId()).jdbc().update("UPDATE quote SET valid_until = current_date - 2 WHERE id = ?::uuid", quoteId);

        sell(owner, quoteId, nails.line(12, 450)).andExpect(status().isConflict());
        sell(owner, quoteId, nails.line(12, 500))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.lines[0].priceSource").value("NORMAL"));
    }

    @Test
    void validDaysFromSettings() throws Exception {
        var owner = enabledBusiness();
        var nails = stocked(owner, "Clavos", 500);
        var today = LocalDate.now(ZoneId.of("America/Lima"));

        quote(owner, owner.session(), nails.line(1, 500)).andExpect(jsonPath("$.validUntil").value(today.plusDays(7).toString()));
        mvc.perform(signed(put("/api/v1/businesses/{b}/sale-settings", owner.businessId()), owner.session())
                        .content("{\"allowSaleWithoutStock\":true,\"defaultPaymentMethod\":\"CASH\",\"quoteValidDays\":15}"))
                .andExpect(status().isNoContent());
        quote(owner, owner.session(), nails.line(1, 500)).andExpect(jsonPath("$.validUntil").value(today.plusDays(15).toString()));
        mvc.perform(signed(put("/api/v1/businesses/{b}/sale-settings", owner.businessId()), owner.session())
                        .content("{\"allowSaleWithoutStock\":true,\"defaultPaymentMethod\":\"CASH\",\"quoteValidDays\":91}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void duplicateUsesTodayPrices() throws Exception {
        var owner = enabledBusiness();
        var nails = stocked(owner, "Clavos", 500);
        tiers(owner, nails, "[{\"minQuantity\":12,\"priceCents\":450}]");
        var quoteId = id(quote(owner, owner.session(), nails.line(12, 450)));
        tiers(owner, nails, "[{\"minQuantity\":12,\"priceCents\":440}]");

        mvc.perform(signed(post("/api/v1/businesses/{b}/quotes/{q}/duplicate", owner.businessId(), quoteId), owner.session()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value("P-000002"))
                .andExpect(jsonPath("$.lines[0].unitPriceCents").value(440))
                .andExpect(jsonPath("$.lines[0].quantity").value(12_000));
    }

    @Test
    void cashierWithoutQuotesCreateGets403() throws Exception {
        var owner = enabledBusiness();
        var nails = stocked(owner, "Clavos", 500);
        tenancy.open(owner.businessId()).jdbc().update(
                "DELETE FROM role_permission WHERE permission = 'QUOTES_CREATE' AND role_id IN (SELECT id FROM role WHERE template_code = 'CASHIER')");
        var cashier = worker(owner, "CASHIER");

        quote(owner, cashier, nails.line(1, 500)).andExpect(status().isForbidden());
    }

    @Test
    void quotesNeedTheExtra() throws Exception {
        var owner = registerBusiness();
        var nails = stocked(owner, "Clavos", 500);

        quote(owner, owner.session(), nails.line(1, 500))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("EXTRA_REQUIRED"));
    }

    private Owner enabledBusiness() throws Exception {
        var owner = registerBusiness();
        tenancy.open(owner.businessId()).jdbc().update("INSERT INTO business_capability (capability) VALUES ('WHOLESALE')");
        return owner;
    }

    private Item stocked(Owner owner, String name, int priceCents) throws Exception {
        var created = mvc.perform(signed(post("/api/v1/businesses/{id}/products", owner.businessId()), owner.session())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content("""
                                {"kind":"PRODUCT","name":"%s","unit":"UNIT","tracking":"NONE","requiresPrescription":false,
                                 "presentations":[{"name":"Unidad","factor":1000,"priceCents":%d}]}
                                """.formatted(name, priceCents)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(created, "$.id");
        var detail = mvc.perform(get("/api/v1/businesses/{id}/products/{p}", owner.businessId(), id).cookie(owner.session()))
                .andReturn().getResponse().getContentAsString();
        var item = new Item(id, JsonPath.read(detail, "$.presentations[0].id"));
        mvc.perform(signed(post("/api/v1/businesses/{id}/stock-movements", owner.businessId()), owner.session())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content("{\"productId\":\"%s\",\"branchId\":\"%s\",\"action\":\"OPENING\",\"quantity\":1000000}".formatted(id, branch(owner))))
                .andExpect(status().isCreated());
        return item;
    }

    private void tiers(Owner owner, Item item, String tiers) throws Exception {
        mvc.perform(signed(put("/api/v1/businesses/{b}/products/{p}/presentations/{pr}/tiers", owner.businessId(), item.id(), item.presentationId()), owner.session())
                        .content("{\"tiers\":%s}".formatted(tiers)))
                .andExpect(status().isNoContent());
    }

    private ResultActions quote(Owner owner, Cookie session, String... lines) throws Exception {
        return mvc.perform(signed(post("/api/v1/businesses/{b}/quotes", owner.businessId()), session)
                .content("{\"branchId\":\"%s\",\"buyer\":{\"firstNames\":\"Rosa\",\"phone\":\"987654321\"},\"lines\":[%s]}"
                        .formatted(branch(owner), String.join(",", lines))));
    }

    private ResultActions sell(Owner owner, String quoteId, String... lines) throws Exception {
        return mvc.perform(signed(post("/api/v1/businesses/{id}/sales", owner.businessId()), owner.session())
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .content("{\"branchId\":\"%s\",\"quoteId\":\"%s\",\"payment\":%s,\"lines\":[%s]}"
                        .formatted(branch(owner), quoteId, CASH, String.join(",", lines))));
    }

    private static String id(ResultActions result) throws Exception {
        return JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.id");
    }
}
