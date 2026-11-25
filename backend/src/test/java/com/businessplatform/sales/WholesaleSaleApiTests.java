package com.businessplatform.sales;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.businessplatform.PlatformIntegrationTest;
import com.businessplatform.tenancy.TenancyService;
import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;

/** The counter charges the lowest price that applies: by quantity, or by the kind of customer the sale is for. */
class WholesaleSaleApiTests extends PlatformIntegrationTest {

    private static final String CASH = "{\"method\":\"CASH\"}";

    @Autowired
    TenancyService tenancy;

    private record Item(String id, String presentationId) {

        String line(long units, long seenPriceCents, String extra) {
            return "{\"productId\":\"%s\",\"presentationId\":\"%s\",\"quantity\":%d,\"seenPriceCents\":%d%s}"
                    .formatted(id, presentationId, units * 1000, seenPriceCents, extra);
        }

        String line(long units, long seenPriceCents) {
            return line(units, seenPriceCents, "");
        }
    }

    @Test
    void twelveUnitsChargeTierPrice() throws Exception {
        var owner = enabledBusiness();
        var nails = stocked(owner, "Clavos", 500);
        tiers(owner, nails, "[{\"minQuantity\":12,\"priceCents\":450}]");

        sell(owner, null, nails.line(12, 450))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.totalCents").value(5400))
                .andExpect(jsonPath("$.discountCents").value(0))
                .andExpect(jsonPath("$.lines[0].listPriceCents").value(450))
                .andExpect(jsonPath("$.lines[0].normalPriceCents").value(500))
                .andExpect(jsonPath("$.lines[0].priceSource").value("QUANTITY"));
        sell(owner, null, nails.line(11, 500))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.lines[0].priceSource").value("NORMAL"));
    }

    @Test
    void customerTypePriceAppliesWithCustomerId() throws Exception {
        var owner = enabledBusiness();
        var cement = stocked(owner, "Cemento", 3_000);
        var type = createType(owner, "{\"name\":\"Maestro de obra\",\"percentOff\":10,\"fixedPrices\":[]}");
        var maestro = customer(owner, type);

        sell(owner, maestro, cement.line(2, 2_700))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.totalCents").value(5400))
                .andExpect(jsonPath("$.lines[0].normalPriceCents").value(3000))
                .andExpect(jsonPath("$.lines[0].priceSource").value("CUSTOMER_TYPE"));
        sell(owner, null, cement.line(2, 2_700))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PRICE_CHANGED"));
    }

    @Test
    void unknownCustomerIsNotFound() throws Exception {
        var owner = enabledBusiness();
        var cement = stocked(owner, "Cemento", 3_000);

        sell(owner, UUID.randomUUID().toString(), cement.line(1, 3_000)).andExpect(status().isNotFound());
    }

    @Test
    void featureOffIgnoresTiers() throws Exception {
        var owner = enabledBusiness();
        var nails = stocked(owner, "Clavos", 500);
        tiers(owner, nails, "[{\"minQuantity\":12,\"priceCents\":450}]");
        tenancy.open(owner.businessId()).jdbc().update("DELETE FROM business_capability WHERE capability = 'WHOLESALE'");

        sell(owner, null, nails.line(12, 500))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.lines[0].listPriceCents").value(500))
                .andExpect(jsonPath("$.lines[0].priceSource").value("NORMAL"));
        sell(owner, null, nails.line(12, 450)).andExpect(status().isConflict());
    }

    @Test
    void staleSeenWholesalePriceAtCounterIsConflict() throws Exception {
        var owner = enabledBusiness();
        var nails = stocked(owner, "Clavos", 500);
        tiers(owner, nails, "[{\"minQuantity\":12,\"priceCents\":450}]");

        sell(owner, null, nails.line(11, 450))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PRICE_CHANGED"));
    }

    @Test
    void cashierDiscountMeasuredFromWholesalePrice() throws Exception {
        var owner = enabledBusiness();
        var cashier = worker(owner, "CASHIER");
        var nails = stocked(owner, "Clavos", 500);
        tiers(owner, nails, "[{\"minQuantity\":12,\"priceCents\":450}]");

        // 4.9 % below the wholesale price is within the cashier's 5 %, though it is 14 % below the normal price.
        cashierSells(owner, cashier, nails.line(12, 450, ",\"unitPriceCents\":428"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.lines[0].listPriceCents").value(450))
                .andExpect(jsonPath("$.lines[0].unitPriceCents").value(428));
        cashierSells(owner, cashier, nails.line(12, 450, ",\"unitPriceCents\":420")).andExpect(status().isForbidden());
    }

    @Test
    void saleCustomerFillsCreditCustomer() throws Exception {
        var owner = enabledBusiness();
        tenancy.open(owner.businessId()).jdbc().update("INSERT INTO business_capability (capability) VALUES ('CUSTOMER_CREDIT') ON CONFLICT DO NOTHING");
        var cement = stocked(owner, "Cemento", 3_000);
        var buyer = customer(owner, null);

        mvc.perform(signed(post("/api/v1/businesses/{id}/sales", owner.businessId()), owner.session())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content("{\"branchId\":\"%s\",\"customerId\":\"%s\",\"payment\":%s,\"credit\":{\"amountCents\":1000},\"lines\":[%s]}"
                                .formatted(branch(owner), buyer, CASH, cement.line(1, 3_000))))
                .andExpect(status().isCreated());
        mvc.perform(get("/api/v1/businesses/{b}/customers/{c}", owner.businessId(), buyer).cookie(owner.session()))
                .andExpect(jsonPath("$.balanceCents").value(1000));
    }

    @Test
    void offlineSaleKeepsWholesalePriceSeenBeforeChange() throws Exception {
        var owner = enabledBusiness();
        var nails = stocked(owner, "Clavos", 500);
        tiers(owner, nails, "[{\"minQuantity\":12,\"priceCents\":450}]");
        tiers(owner, nails, "[{\"minQuantity\":12,\"priceCents\":440}]");

        offline(owner, null, nails.line(12, 450))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.priceChanged").value(true))
                .andExpect(jsonPath("$.lines[0].listPriceCents").value(450))
                .andExpect(jsonPath("$.lines[0].priceSource").value("QUANTITY"));
    }

    @Test
    void offlineSaleKeepsTypePercentSeenBeforeChange() throws Exception {
        var owner = enabledBusiness();
        var cement = stocked(owner, "Cemento", 3_000);
        var type = createType(owner, "{\"name\":\"Maestro\",\"percentOff\":10,\"fixedPrices\":[]}");
        var maestro = customer(owner, type);
        mvc.perform(signed(put("/api/v1/businesses/{b}/customer-types/{t}", owner.businessId(), type), owner.session())
                        .content("{\"name\":\"Maestro\",\"percentOff\":20,\"fixedPrices\":[]}"))
                .andExpect(status().isNoContent());

        offline(owner, maestro, cement.line(1, 2_700))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.lines[0].listPriceCents").value(2700))
                .andExpect(jsonPath("$.lines[0].priceSource").value("CUSTOMER_TYPE"));
    }

    @Test
    void offlineSaleWithNeverOfferedPriceIsRejected() throws Exception {
        var owner = enabledBusiness();
        var nails = stocked(owner, "Clavos", 500);
        tiers(owner, nails, "[{\"minQuantity\":12,\"priceCents\":450}]");

        offline(owner, null, nails.line(12, 430))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("PRICE_UNKNOWN"));
    }

    @Test
    void offlineDeviceWithoutWholesaleChargesNormal() throws Exception {
        var owner = enabledBusiness();
        var nails = stocked(owner, "Clavos", 500);
        tiers(owner, nails, "[{\"minQuantity\":12,\"priceCents\":450}]");

        offline(owner, null, nails.line(12, 500))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.lines[0].listPriceCents").value(500))
                .andExpect(jsonPath("$.lines[0].priceSource").value("NORMAL"));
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

    private String createType(Owner owner, String body) throws Exception {
        var created = mvc.perform(signed(post("/api/v1/businesses/{b}/customer-types", owner.businessId()), owner.session()).content(body))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(created, "$.id");
    }

    private String customer(Owner owner, String typeId) throws Exception {
        var created = mvc.perform(signed(post("/api/v1/businesses/{b}/customers", owner.businessId()), owner.session())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content("{\"kind\":\"PERSON\",\"name\":{\"firstNames\":\"Juan\",\"paternalSurname\":\"Quispe\"},\"customerTypeId\":%s}"
                                .formatted(typeId == null ? "null" : "\"" + typeId + "\"")))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(created, "$.id");
    }

    private String body(Owner owner, String customerId, String offline, String... lines) throws Exception {
        return "{\"branchId\":\"%s\",%s%s\"payment\":%s,\"lines\":[%s]}".formatted(
                branch(owner), customerId == null ? "" : "\"customerId\":\"%s\",".formatted(customerId), offline, CASH, String.join(",", lines));
    }

    private ResultActions sell(Owner owner, String customerId, String... lines) throws Exception {
        return sellAs(owner, owner.session(), customerId, lines);
    }

    private ResultActions cashierSells(Owner owner, Cookie session, String... lines) throws Exception {
        return sellAs(owner, session, null, lines);
    }

    private ResultActions sellAs(Owner owner, Cookie session, String customerId, String... lines) throws Exception {
        return mvc.perform(signed(post("/api/v1/businesses/{id}/sales", owner.businessId()), session)
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .content(body(owner, customerId, "", lines)));
    }

    private ResultActions offline(Owner owner, String customerId, String... lines) throws Exception {
        var offline = "\"offline\":{\"ref\":\"%s\",\"soldAt\":\"%s\"},".formatted(UUID.randomUUID().toString().substring(0, 8).toUpperCase(), Instant.now().minusSeconds(60));
        return mvc.perform(signed(post("/api/v1/businesses/{id}/sales", owner.businessId()), owner.session())
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .content(body(owner, customerId, offline, lines)));
    }
}
