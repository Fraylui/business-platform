package com.businessplatform.wholesale;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.businessplatform.PlatformIntegrationTest;
import com.businessplatform.tenancy.TenancyService;
import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;

class WholesaleApiTests extends PlatformIntegrationTest {

    @Autowired
    TenancyService tenancy;

    private record Product(String id, String presentationId) {}

    @Test
    void ownerSetsTiersAndReadsThemBack() throws Exception {
        var owner = enabledBusiness();
        var cement = product(owner, "Cemento", 3_000);

        tiers(owner, owner.session(), cement, "[{\"minQuantity\":10,\"priceCents\":2900},{\"minQuantity\":50,\"priceCents\":2800}]")
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/businesses/{b}/products/{p}/tiers", owner.businessId(), cement.id()).cookie(owner.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].presentationId").value(cement.presentationId()))
                .andExpect(jsonPath("$[0].tiers[0].minQuantity").value(10))
                .andExpect(jsonPath("$[0].tiers[1].priceCents").value(2800));

        tiers(owner, owner.session(), cement, "[]").andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/businesses/{b}/products/{p}/tiers", owner.businessId(), cement.id()).cookie(owner.session()))
                .andExpect(jsonPath("$[0].tiers").isEmpty());
    }

    @Test
    void invalidTiersReturn422WithCode() throws Exception {
        var owner = enabledBusiness();
        var cement = product(owner, "Cemento", 3_000);

        tiers(owner, owner.session(), cement, "[{\"minQuantity\":10,\"priceCents\":3000}]")
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("TIER_PRICE"));
        tiers(owner, owner.session(), cement, "[{\"minQuantity\":2,\"priceCents\":2990},{\"minQuantity\":3,\"priceCents\":2980},{\"minQuantity\":4,\"priceCents\":2970},{\"minQuantity\":5,\"priceCents\":2960}]")
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("TOO_MANY_TIERS"));
    }

    @Test
    void tiersOfAPresentationFromAnotherProductAreNotFound() throws Exception {
        var owner = enabledBusiness();
        var cement = product(owner, "Cemento", 3_000);
        var nails = product(owner, "Clavos", 500);

        mvc.perform(signed(put("/api/v1/businesses/{b}/products/{p}/presentations/{pr}/tiers", owner.businessId(), cement.id(), nails.presentationId()), owner.session())
                        .content("{\"tiers\":[]}"))
                .andExpect(status().isNotFound());
    }

    @Test
    void featureOffReturns403() throws Exception {
        var owner = registerBusiness();
        var cement = product(owner, "Cemento", 3_000);

        tiers(owner, owner.session(), cement, "[]")
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("EXTRA_REQUIRED"));
        mvc.perform(get("/api/v1/businesses/{b}/customer-types", owner.businessId()).cookie(owner.session()))
                .andExpect(status().isForbidden());
    }

    @Test
    void typeWithFixedPricesIsListedWithItsCustomers() throws Exception {
        var owner = enabledBusiness();
        var cement = product(owner, "Cemento", 3_000);
        var id = createType(owner, "{\"name\":\"Maestro de obra\",\"percentOff\":5,\"fixedPrices\":[{\"presentationId\":\"%s\",\"priceCents\":2700}]}"
                .formatted(cement.presentationId()));
        customer(owner, id);

        mvc.perform(get("/api/v1/businesses/{b}/customer-types", owner.businessId()).cookie(owner.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(id))
                .andExpect(jsonPath("$[0].name").value("Maestro de obra"))
                .andExpect(jsonPath("$[0].percentOff").value(5))
                .andExpect(jsonPath("$[0].customers").value(1))
                .andExpect(jsonPath("$[0].fixedPrices[0].productName").value("Cemento"))
                .andExpect(jsonPath("$[0].fixedPrices[0].normalPriceCents").value(3000))
                .andExpect(jsonPath("$[0].fixedPrices[0].priceCents").value(2700));
    }

    @Test
    void typeFixedPriceAboveNormalIsRejected() throws Exception {
        var owner = enabledBusiness();
        var cement = product(owner, "Cemento", 3_000);

        typeRequest(owner, post("/api/v1/businesses/{b}/customer-types", owner.businessId()),
                "{\"name\":\"Maestro\",\"percentOff\":0,\"fixedPrices\":[{\"presentationId\":\"%s\",\"priceCents\":3100}]}".formatted(cement.presentationId()))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("TYPE_PRICE"));
    }

    @Test
    void typeNameIsUniqueIgnoringCase() throws Exception {
        var owner = enabledBusiness();
        createType(owner, "{\"name\":\"Bodeguero\",\"percentOff\":3,\"fixedPrices\":[]}");

        typeRequest(owner, post("/api/v1/businesses/{b}/customer-types", owner.businessId()), "{\"name\":\"BODEGUERO\",\"percentOff\":4,\"fixedPrices\":[]}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TYPE_NAME_TAKEN"));
    }

    @Test
    void ownerRenamesAType() throws Exception {
        var owner = enabledBusiness();
        var id = createType(owner, "{\"name\":\"Bodeguero\",\"percentOff\":3,\"fixedPrices\":[]}");

        typeRequest(owner, put("/api/v1/businesses/{b}/customer-types/{t}", owner.businessId(), id), "{\"name\":\"Bodega\",\"percentOff\":4,\"fixedPrices\":[]}")
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/businesses/{b}/customer-types", owner.businessId()).cookie(owner.session()))
                .andExpect(jsonPath("$[0].name").value("Bodega"))
                .andExpect(jsonPath("$[0].percentOff").value(4));
    }

    @Test
    void elevenTypesRejected() throws Exception {
        var owner = enabledBusiness();
        for (var i = 1; i <= 10; i++) {
            createType(owner, "{\"name\":\"Tipo %d\",\"percentOff\":1,\"fixedPrices\":[]}".formatted(i));
        }

        typeRequest(owner, post("/api/v1/businesses/{b}/customer-types", owner.businessId()), "{\"name\":\"Tipo 11\",\"percentOff\":1,\"fixedPrices\":[]}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TOO_MANY_TYPES"));
    }

    @Test
    void cashierCannotManageTypes() throws Exception {
        var owner = enabledBusiness();
        var cashier = worker(owner, "CASHIER");
        var cement = product(owner, "Cemento", 3_000);

        mvc.perform(signed(post("/api/v1/businesses/{b}/customer-types", owner.businessId()), cashier)
                        .content("{\"name\":\"Maestro\",\"percentOff\":5,\"fixedPrices\":[]}"))
                .andExpect(status().isForbidden());
        tiers(owner, cashier, cement, "[]").andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/businesses/{b}/customer-types", owner.businessId()).cookie(cashier)).andExpect(status().isOk());
    }

    @Test
    void cashierCannotGiveACustomerAType() throws Exception {
        var owner = enabledBusiness();
        var cashier = worker(owner, "CASHIER");
        var type = createType(owner, "{\"name\":\"Maestro\",\"percentOff\":5,\"fixedPrices\":[]}");

        mvc.perform(signed(post("/api/v1/businesses/{b}/customers", owner.businessId()), cashier)
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content(customerBody(type)))
                .andExpect(status().isForbidden());
    }

    @Test
    void customerGetsTypeAndListFiltersByType() throws Exception {
        var owner = enabledBusiness();
        var type = createType(owner, "{\"name\":\"Maestro\",\"percentOff\":5,\"fixedPrices\":[]}");
        var maestro = customer(owner, type);
        customer(owner, null);

        mvc.perform(get("/api/v1/businesses/{b}/customers/{c}", owner.businessId(), maestro).cookie(owner.session()))
                .andExpect(jsonPath("$.customerTypeId").value(type))
                .andExpect(jsonPath("$.customerTypeName").value("Maestro"));
        mvc.perform(get("/api/v1/businesses/{b}/customers", owner.businessId()).param("customerTypeId", type).cookie(owner.session()))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(maestro))
                .andExpect(jsonPath("$[0].customerTypeName").value("Maestro"));
    }

    @Test
    void unknownTypeOnCustomerIsRejected() throws Exception {
        var owner = enabledBusiness();

        mvc.perform(signed(post("/api/v1/businesses/{b}/customers", owner.businessId()), owner.session())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content(customerBody(UUID.randomUUID().toString())))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("CUSTOMER_TYPE_UNKNOWN"));
    }

    @Test
    void deletingTypeLeavesCustomersWithoutType() throws Exception {
        var owner = enabledBusiness();
        var type = createType(owner, "{\"name\":\"Maestro\",\"percentOff\":5,\"fixedPrices\":[]}");
        var maestro = customer(owner, type);

        mvc.perform(signed(delete("/api/v1/businesses/{b}/customer-types/{t}", owner.businessId(), type), owner.session()))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/businesses/{b}/customers/{c}", owner.businessId(), maestro).cookie(owner.session()))
                .andExpect(jsonPath("$.customerTypeId").doesNotExist());
        mvc.perform(signed(delete("/api/v1/businesses/{b}/customer-types/{t}", owner.businessId(), type), owner.session()))
                .andExpect(status().isNotFound());
    }

    private Owner enabledBusiness() throws Exception {
        var owner = registerBusiness();
        tenancy.open(owner.businessId()).jdbc().update("INSERT INTO business_capability (capability) VALUES ('WHOLESALE')");
        return owner;
    }

    private Product product(Owner owner, String name, int priceCents) throws Exception {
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
        return new Product(id, JsonPath.read(detail, "$.presentations[0].id"));
    }

    private ResultActions tiers(Owner owner, Cookie session, Product product, String tiers) throws Exception {
        return mvc.perform(signed(put("/api/v1/businesses/{b}/products/{p}/presentations/{pr}/tiers", owner.businessId(), product.id(), product.presentationId()), session)
                .content("{\"tiers\":%s}".formatted(tiers)));
    }

    private ResultActions typeRequest(Owner owner, org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request, String body) throws Exception {
        return mvc.perform(signed(request, owner.session()).content(body));
    }

    private String createType(Owner owner, String body) throws Exception {
        var created = typeRequest(owner, post("/api/v1/businesses/{b}/customer-types", owner.businessId()), body)
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(created, "$.id");
    }

    private static String customerBody(String typeId) {
        return """
                {"kind":"PERSON","name":{"firstNames":"Juan","paternalSurname":"Quispe%s"},"customerTypeId":%s}
                """.formatted(UUID.randomUUID().toString().substring(0, 4).replaceAll("[0-9-]", "a"), typeId == null ? "null" : "\"" + typeId + "\"");
    }

    private String customer(Owner owner, String typeId) throws Exception {
        var created = mvc.perform(signed(post("/api/v1/businesses/{b}/customers", owner.businessId()), owner.session())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content(customerBody(typeId)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(created, "$.id");
    }
}
