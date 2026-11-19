package com.businessplatform.sales;

import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasSize;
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

class SaleCatalogApiTests extends PlatformIntegrationTest {

    private static final String NEW_PASSWORD = "otra frase larga y segura";

    @Test
    void partOfTheNameBrandOrCompatibleMotorcycleFindsTheProduct() throws Exception {
        var owner = registerBusiness();
        create(owner, product("Amoxicilina 500 mg", "\"brand\":\"Genfar\""));
        create(owner, product("Bujía", "\"brand\":\"NGK\",\"compatibility\":\"Pulsar 180, Honda CG 125\""));

        catalog(owner, "search", "amox 500").andExpect(jsonPath("$.items", hasSize(1))).andExpect(jsonPath("$.frequent").value(false));
        catalog(owner, "search", "GENFAR").andExpect(jsonPath("$.items[0].name").value("Amoxicilina 500 mg"));
        catalog(owner, "search", "pulsar 180").andExpect(jsonPath("$.items[0].name").value("Bujía"));
        catalog(owner, "search", "bujia ngk").andExpect(jsonPath("$.items", hasSize(1)));
        catalog(owner, "search", "100%").andExpect(jsonPath("$.items", hasSize(0)));
    }

    @Test
    void theSameProductOfDifferentBrandsKeepsItsOwnPriceAndStock() throws Exception {
        var owner = registerBusiness();
        var motul = create(owner, product("Aceite 20W-50", "\"brand\":\"Motul\"", 4_500));
        create(owner, product("Aceite 20W-50", "\"brand\":\"Castrol\"", 3_800));
        stock(owner, motul, "\"action\":\"OPENING\",\"quantity\":2000");

        catalog(owner, "search", "aceite 20w")
                .andExpect(jsonPath("$.items", hasSize(2)))
                .andExpect(jsonPath("$.items[?(@.brand=='Motul')].presentations[0].priceCents").value(4_500))
                .andExpect(jsonPath("$.items[?(@.brand=='Motul')].available").value(2_000))
                .andExpect(jsonPath("$.items[?(@.brand=='Castrol')].presentations[0].priceCents").value(3_800))
                .andExpect(jsonPath("$.items[?(@.brand=='Castrol')].availability").value("NEVER_STOCKED"));
        catalog(owner, "brand", "castrol").andExpect(jsonPath("$.items", hasSize(1)));
    }

    @Test
    void aBazaarCanFilterItsVeryDifferentProductsByLine() throws Exception {
        var owner = registerBusiness();
        create(owner, product("Peluche oso", "\"lineName\":\"Peluches\""));
        create(owner, product("Reloj de pared", "\"lineName\":\"Regalos\""));

        catalog(owner, "line", "peluches").andExpect(jsonPath("$.items", hasSize(1))).andExpect(jsonPath("$.items[0].lineName").value("Peluches"));
    }

    @Test
    void aBarcodeFindsTheExactProduct() throws Exception {
        var owner = registerBusiness();
        create(owner, """
                {"kind":"PRODUCT","name":"Gaseosa","unit":"UNIT","tracking":"NONE","requiresPrescription":false,
                 "presentations":[{"name":"Botella","factor":1000,"priceCents":250,"barcode":"7751234567890"}]}
                """);

        catalog(owner, "search", "7751234567890")
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.items[0].presentations[0].barcode").value("7751234567890"));
    }

    @Test
    void eachProductSaysWhetherItCanBeSold() throws Exception {
        var owner = registerBusiness();
        var ranOut = create(owner, product("Sal", ""));
        stock(owner, ranOut, "\"action\":\"OPENING\",\"quantity\":1000");
        stock(owner, ranOut, "\"action\":\"LOSS\",\"quantity\":1000");
        var expired = create(owner, product("Jarabe", "\"tracking\":\"LOT\""));
        stock(owner, expired, "\"action\":\"OPENING\",\"quantity\":1000,\"expiresOn\":\"2020-01-01\"");
        var fresh = create(owner, product("Gotas", "\"tracking\":\"LOT\""));
        stock(owner, fresh, "\"action\":\"OPENING\",\"quantity\":1000,\"expiresOn\":\"2020-01-01\",\"lotCode\":\"VIEJO\"");
        stock(owner, fresh, "\"action\":\"OPENING\",\"quantity\":2000,\"expiresOn\":\"2099-01-01\",\"lotCode\":\"NUEVO\"");
        create(owner, """
                {"kind":"SERVICE","name":"Corte","unit":"UNIT","tracking":"NONE","requiresPrescription":false,
                 "presentations":[{"name":"Servicio","factor":1000,"priceCents":1500}]}
                """);

        catalog(owner, "search", "sal").andExpect(jsonPath("$.items[0].availability").value("OUT_OF_STOCK"));
        catalog(owner, "search", "jarabe").andExpect(jsonPath("$.items[0].availability").value("EXPIRED")).andExpect(jsonPath("$.items[0].available").value(0));
        catalog(owner, "search", "gotas")
                .andExpect(jsonPath("$.items[0].availability").value("AVAILABLE"))
                .andExpect(jsonPath("$.items[0].available").value(2_000))
                .andExpect(jsonPath("$.items[0].nearestExpiry").value("2099-01-01"));
        catalog(owner, "search", "corte").andExpect(jsonPath("$.items[0].availability").value("SERVICE")).andExpect(jsonPath("$.items[0].service").value(true));
    }

    @Test
    void serialsAreOfferedByVariant() throws Exception {
        var owner = registerBusiness();
        var phone = create(owner, product("Celular", "\"tracking\":\"SERIAL\",\"serialKind\":\"GENERIC\""));
        stock(owner, phone, "\"action\":\"OPENING\",\"quantity\":2000,\"serials\":[\"B-2\",\"A-1\"]");

        catalog(owner, "search", "celular").andExpect(jsonPath("$.items[0].variants[0].serials", containsInAnyOrder("A-1", "B-2")));
    }

    @Test
    void whatCannotBeSoldSuggestsOnlyAlternativesThatCan() throws Exception {
        var owner = registerBusiness();
        var missing = create(owner, product("Leche Gloria", ""));
        var available = create(owner, product("Leche Laive", ""));
        var alsoMissing = create(owner, product("Leche Bonlé", ""));
        stock(owner, available, "\"action\":\"OPENING\",\"quantity\":3000");

        alternatives(owner.session(), owner, missing, List.of(available, alsoMissing)).andExpect(status().isNoContent());

        mvc.perform(get("/api/v1/businesses/{id}/products/{p}/alternatives", owner.businessId(), missing).cookie(owner.session()))
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].name").value("Leche Laive"))
                .andExpect(jsonPath("$[1].id").value(alsoMissing));
        catalog(owner, "search", "gloria")
                .andExpect(jsonPath("$.items[0].alternatives", hasSize(1)))
                .andExpect(jsonPath("$.items[0].alternatives[0].name").value("Leche Laive"))
                .andExpect(jsonPath("$.items[0].alternatives[0].available").value(3_000));
    }

    @Test
    void alternativesMustMakeSense() throws Exception {
        var owner = registerBusiness();
        var product = create(owner, product("Pan", ""));

        alternatives(owner.session(), owner, product, List.of(product)).andExpect(status().isUnprocessableContent());
        alternatives(owner.session(), owner, product, List.of(UUID.randomUUID().toString())).andExpect(status().isUnprocessableContent());
        alternatives(owner.session(), owner, UUID.randomUUID().toString(), List.of()).andExpect(status().isNotFound());
        var many = List.of(create(owner, product("A1", "")), create(owner, product("A2", "")), create(owner, product("A3", "")),
                create(owner, product("A4", "")), create(owner, product("A5", "")), create(owner, product("A6", "")));
        alternatives(owner.session(), owner, product, many).andExpect(status().isUnprocessableContent());
        alternatives(worker(owner, "CASHIER"), owner, product, List.of()).andExpect(status().isForbidden());
        var controlled = create(owner, product("Clonazepam", "\"controlled\":true"));
        alternatives(owner.session(), owner, product, List.of(controlled))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value("Un medicamento controlado no se puede ofrecer en lugar de otro producto."));
    }

    @Test
    void beforeTypingTheCounterShowsWhatSellsMost() throws Exception {
        var owner = registerBusiness();
        var popular = create(owner, product("Popular", ""));
        create(owner, product("Otro", ""));
        var detail = mvc.perform(get("/api/v1/businesses/{id}/products/{p}", owner.businessId(), popular).cookie(owner.session()))
                .andReturn().getResponse().getContentAsString();

        catalog(owner, "search", "").andExpect(jsonPath("$.frequent").value(false)).andExpect(jsonPath("$.items", hasSize(2)));
        mvc.perform(signed(post("/api/v1/businesses/{id}/sales", owner.businessId()), owner.session())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content("{\"branchId\":\"%s\",\"payment\":{\"method\":\"CASH\"},\"lines\":[{\"productId\":\"%s\",\"presentationId\":\"%s\",\"quantity\":1000,\"seenPriceCents\":150}]}"
                                .formatted(branch(owner), popular, JsonPath.<String>read(detail, "$.presentations[0].id"))))
                .andExpect(status().isCreated());

        catalog(owner, "search", "").andExpect(jsonPath("$.frequent").value(true)).andExpect(jsonPath("$.items", hasSize(1))).andExpect(jsonPath("$.items[0].name").value("Popular"));
        catalog(owner, "everything", "true").andExpect(jsonPath("$.frequent").value(false)).andExpect(jsonPath("$.items", hasSize(2)));
    }

    @Test
    void onlyPeopleWhoSellSeeTheCounterCatalog() throws Exception {
        var owner = registerBusiness();
        var stranger = registerBusiness();

        mvc.perform(get("/api/v1/businesses/{id}/branches/{b}/sale-catalog", owner.businessId(), branch(owner)).cookie(worker(owner, "WAREHOUSE")))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/businesses/{id}/branches/{b}/sale-catalog", owner.businessId(), branch(owner)).cookie(stranger.session()))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/businesses/{id}/branches/{b}/sale-catalog", owner.businessId(), UUID.randomUUID()).cookie(owner.session()))
                .andExpect(status().isNotFound());
    }

    private static String product(String name, String extra) {
        return product(name, extra, 150);
    }

    private static String product(String name, String extra, int priceCents) {
        var fields = extra.isEmpty() ? "" : "," + extra;
        var tracking = extra.contains("\"tracking\"") ? "" : ",\"tracking\":\"NONE\"";
        return """
                {"kind":"PRODUCT","name":"%s","unit":"UNIT","requiresPrescription":false%s%s,
                 "presentations":[{"name":"Unidad","factor":1000,"priceCents":%d}]}
                """.formatted(name, tracking, fields, priceCents);
    }

    private String create(Owner owner, String body) throws Exception {
        var created = mvc.perform(signed(post("/api/v1/businesses/{id}/products", owner.businessId()), owner.session())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content(body))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(created, "$.id");
    }

    private void stock(Owner owner, String productId, String fields) throws Exception {
        mvc.perform(signed(post("/api/v1/businesses/{id}/stock-movements", owner.businessId()), owner.session())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content("{\"productId\":\"%s\",\"branchId\":\"%s\",%s}".formatted(productId, branch(owner), fields)))
                .andExpect(status().isCreated());
    }

    private ResultActions catalog(Owner owner, String parameter, String value) throws Exception {
        return mvc.perform(get("/api/v1/businesses/{id}/branches/{b}/sale-catalog", owner.businessId(), branch(owner)).param(parameter, value).cookie(owner.session()))
                .andExpect(status().isOk());
    }

    private ResultActions alternatives(Cookie session, Owner owner, String productId, List<String> ids) throws Exception {
        var body = ids.stream().map("\"%s\""::formatted).toList();
        return mvc.perform(signed(put("/api/v1/businesses/{id}/products/{p}/alternatives", owner.businessId(), productId), session)
                .content("{\"productIds\":[%s]}".formatted(String.join(",", body))));
    }

    private String branch(Owner owner) throws Exception {
        var branches = mvc.perform(get("/api/v1/businesses/{id}/branches", owner.businessId()).cookie(owner.session()))
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(branches, "$[0].id");
    }

    private Cookie worker(Owner owner, String template) throws Exception {
        var roles = mvc.perform(get("/api/v1/businesses/{id}/roles", owner.businessId()).cookie(owner.session()))
                .andReturn().getResponse().getContentAsString();
        var roleId = JsonPath.<List<String>>read(roles, "$[?(@.templateCode=='%s')].id".formatted(template)).getFirst();
        var phone = nextPhone();
        var body = """
                {"firstNames":"Luis Alberto","paternalSurname":"Tineo","maternalSurname":"Cárdenas",
                 "phone":"%s","roleId":"%s","branchIds":["%s"]}
                """.formatted(phone, roleId, branch(owner));
        var added = mvc.perform(signed(post("/api/v1/businesses/{id}/staff", owner.businessId()), owner.session()).content(body))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        var temporary = JsonPath.<String>read(added, "$.temporaryPassword");
        var session = login(phone, temporary);
        mvc.perform(signed(post("/api/v1/auth/password"), session)
                        .content("{\"currentPassword\":\"%s\",\"newPassword\":\"%s\"}".formatted(temporary, NEW_PASSWORD)))
                .andExpect(status().isNoContent());
        return session;
    }
}
