package com.businessplatform.purchase;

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

class SupplierApiTests extends PlatformIntegrationTest {

    private static final String NEW_PASSWORD = "otra frase larga y segura";
    private static final String DISTRIBUTOR = """
            {"kind":"COMPANY","name":{"legalName":"Distribuidora Andina S.A.C.","tradeName":"Andina"},
             "phone":"966111222","documentType":"RUC","documentNumber":"20123456789","creditDays":15,"note":"Viene los martes"}
            """;

    @Test
    void whoBuysRegistersSuppliersAndFindsThemByAnyDetail() throws Exception {
        var owner = registerBusiness();
        var warehouse = worker(owner, "WAREHOUSE");

        var created = create(warehouse, owner, DISTRIBUTOR).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        var id = JsonPath.<String>read(created, "$.id");
        create(owner.session(), owner, "{\"name\":{\"firstNames\":\"Mario\",\"paternalSurname\":\"Huamaní\",\"maternalSurname\":\"Rojas\"}}")
                .andExpect(status().isCreated());

        search(owner.session(), owner, "andina").andExpect(jsonPath("$", hasSize(1))).andExpect(jsonPath("$[0].displayName").value("Andina (Distribuidora Andina S.A.C.)"));
        search(owner.session(), owner, "huamani").andExpect(jsonPath("$[0].name.maternalSurname").value("Rojas"));
        search(owner.session(), owner, "20123456789").andExpect(jsonPath("$[0].creditDays").value(15));
        search(owner.session(), owner, "").andExpect(jsonPath("$", hasSize(2)));
        mvc.perform(get("/api/v1/businesses/{id}/suppliers/{s}", owner.businessId(), id).cookie(warehouse))
                .andExpect(jsonPath("$.note").value("Viene los martes"))
                .andExpect(jsonPath("$.owedCents").value(0))
                .andExpect(jsonPath("$.version").value(1));
    }

    @Test
    void onlyWhoBuysTouchesSuppliers() throws Exception {
        var owner = registerBusiness();
        var cashier = worker(owner, "CASHIER");

        create(cashier, owner, DISTRIBUTOR).andExpect(status().isForbidden());
        search(cashier, owner, "").andExpect(status().isForbidden());
        var id = JsonPath.<String>read(create(owner.session(), owner, DISTRIBUTOR).andReturn().getResponse().getContentAsString(), "$.id");

        update(cashier, owner, id, "{\"version\":1,\"supplier\":{\"name\":{\"firstNames\":\"X\"}}}").andExpect(status().isForbidden());
        update(owner.session(), owner, id, "{\"version\":1,\"supplier\":{\"kind\":\"COMPANY\",\"name\":{\"legalName\":\"Distribuidora Andina S.A.C.\"},\"creditDays\":30}}")
                .andExpect(status().isNoContent());
        update(owner.session(), owner, id, "{\"version\":1,\"supplier\":{\"kind\":\"COMPANY\",\"name\":{\"legalName\":\"Otra\"}}}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SUPPLIER_CHANGED"));
        mvc.perform(get("/api/v1/businesses/{id}/suppliers/{s}", owner.businessId(), id).cookie(owner.session()))
                .andExpect(jsonPath("$.creditDays").value(30))
                .andExpect(jsonPath("$.name.tradeName").doesNotExist())
                .andExpect(jsonPath("$.version").value(2));
    }

    @Test
    void supplierDataIsChecked() throws Exception {
        var owner = registerBusiness();
        create(owner.session(), owner, DISTRIBUTOR).andExpect(status().isCreated());

        create(owner.session(), owner, DISTRIBUTOR).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("SUPPLIER_DOCUMENT_TAKEN"));
        create(owner.session(), owner, "{\"kind\":\"COMPANY\",\"name\":{\"legalName\":\" \"}}")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("INVALID_NAME"));
        create(owner.session(), owner, "{\"name\":{\"firstNames\":\"Mario\"},\"creditDays\":400}")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("INVALID_CREDIT_DAYS"));
        create(owner.session(), owner, "{\"name\":{\"firstNames\":\"Mario\"},\"documentType\":\"RUC\",\"documentNumber\":\"123\"}")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("INVALID_DOCUMENT"));
    }

    @Test
    void suppliersStayInsideTheirBusinessAndRetriesKeepOne() throws Exception {
        var owner = registerBusiness();
        var stranger = registerBusiness();
        var key = UUID.randomUUID().toString();
        String id = null;
        for (var attempt = 0; attempt < 2; attempt++) {
            var created = mvc.perform(signed(post("/api/v1/businesses/{id}/suppliers", owner.businessId()), owner.session())
                            .header("Idempotency-Key", key)
                            .content(DISTRIBUTOR))
                    .andExpect(status().isCreated())
                    .andReturn().getResponse().getContentAsString();
            id = JsonPath.read(created, "$.id");
        }

        search(owner.session(), owner, "").andExpect(jsonPath("$", hasSize(1)));
        search(stranger.session(), stranger, "andina").andExpect(jsonPath("$", hasSize(0)));
        mvc.perform(get("/api/v1/businesses/{id}/suppliers/{s}", owner.businessId(), id).cookie(stranger.session())).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/businesses/{id}/suppliers/{s}", stranger.businessId(), id).cookie(stranger.session())).andExpect(status().isNotFound());
    }

    private ResultActions create(Cookie session, Owner owner, String body) throws Exception {
        return mvc.perform(signed(post("/api/v1/businesses/{id}/suppliers", owner.businessId()), session)
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .content(body));
    }

    private ResultActions update(Cookie session, Owner owner, String id, String body) throws Exception {
        return mvc.perform(signed(put("/api/v1/businesses/{id}/suppliers/{s}", owner.businessId(), id), session).content(body));
    }

    private ResultActions search(Cookie session, Owner owner, String text) throws Exception {
        return mvc.perform(get("/api/v1/businesses/{id}/suppliers", owner.businessId()).param("search", text).cookie(session));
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
