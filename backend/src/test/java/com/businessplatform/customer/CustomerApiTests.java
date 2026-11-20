package com.businessplatform.customer;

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

class CustomerApiTests extends PlatformIntegrationTest {

    private static final String NEW_PASSWORD = "otra frase larga y segura";

    @Test
    void aCustomerNeedsOnlyANameAndIsFoundByAnyDetail() throws Exception {
        var owner = registerBusiness();
        var cashier = worker(owner, "CASHIER");

        var created = create(cashier, owner, "{\"name\":{\"firstNames\":\"Rosa Elena\",\"paternalSurname\":\"Quispe\"}}")
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        var rosaId = JsonPath.<String>read(created, "$.id");
        create(owner.session(), owner, "{\"name\":{\"firstNames\":\"Juan\",\"paternalSurname\":\"Pérez\",\"maternalSurname\":\"Huamán\"},\"phone\":\"987654321\",\"documentType\":\"DNI\",\"documentNumber\":\"45678912\",\"creditLimitCents\":5000}")
                .andExpect(status().isCreated());

        search(owner.session(), owner, "rosa").andExpect(jsonPath("$", hasSize(1))).andExpect(jsonPath("$[0].balanceCents").value(0));
        search(owner.session(), owner, "perez").andExpect(jsonPath("$[0].creditLimitCents").value(5000));
        search(owner.session(), owner, "98765").andExpect(jsonPath("$[0].displayName").value("Juan Pérez Huamán"));
        search(owner.session(), owner, "huaman").andExpect(jsonPath("$[0].name.maternalSurname").value("Huamán"));
        search(owner.session(), owner, "45678912").andExpect(jsonPath("$", hasSize(1)));
        create(owner.session(), owner, "{\"kind\":\"COMPANY\",\"name\":{\"legalName\":\"Constructora Andina S.A.C.\",\"tradeName\":\"Andina\"},\"documentType\":\"RUC\",\"documentNumber\":\"20123456789\"}")
                .andExpect(status().isCreated());
        search(owner.session(), owner, "andina").andExpect(jsonPath("$[0].displayName").value("Andina (Constructora Andina S.A.C.)"));
        search(owner.session(), owner, "").andExpect(jsonPath("$", hasSize(3)));
        mvc.perform(get("/api/v1/businesses/{id}/customers/{c}", owner.businessId(), rosaId).cookie(cashier))
                .andExpect(jsonPath("$.name.firstNames").value("Rosa Elena"))
                .andExpect(jsonPath("$.name.paternalSurname").value("Quispe"))
                .andExpect(jsonPath("$.version").value(1));
    }

    @Test
    void onlyWhoAuthorizesCreditSetsLimitsOrEditsCustomers() throws Exception {
        var owner = registerBusiness();
        var professional = worker(owner, "SERVICE_PROFESSIONAL");

        create(professional, owner, "{\"name\":{\"firstNames\":\"Rosa\"},\"creditLimitCents\":1000}")
                .andExpect(status().isForbidden());
        var created = create(professional, owner, "{\"name\":{\"firstNames\":\"Rosa\"}}").andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        var id = JsonPath.<String>read(created, "$.id");

        update(professional, owner, id, "{\"version\":1,\"customer\":{\"name\":{\"firstNames\":\"Rosa\"},\"creditLimitCents\":1000}}").andExpect(status().isForbidden());
        update(owner.session(), owner, id, "{\"version\":1,\"customer\":{\"name\":{\"firstNames\":\"Rosa María\"},\"phone\":\"912345678\",\"creditLimitCents\":1000}}")
                .andExpect(status().isNoContent());
        update(owner.session(), owner, id, "{\"version\":1,\"customer\":{\"name\":{\"firstNames\":\"Otra\"}}}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CUSTOMER_CHANGED"));
        mvc.perform(get("/api/v1/businesses/{id}/customers/{c}", owner.businessId(), id).cookie(owner.session()))
                .andExpect(jsonPath("$.name.firstNames").value("Rosa María"))
                .andExpect(jsonPath("$.creditLimitCents").value(1000))
                .andExpect(jsonPath("$.version").value(2));
    }

    @Test
    void onlyWhoSellsLendsOrReadsReportsSeesTheCustomers() throws Exception {
        var owner = registerBusiness();
        var created = mvc.perform(signed(post("/api/v1/businesses/{id}/roles", owner.businessId()), owner.session())
                        .content("{\"name\":\"Inventario\",\"permissions\":[{\"permission\":\"PRODUCT_MANAGE\",\"scope\":\"ALL\"}],\"limits\":{}}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        var stocker = workerWithRole(owner, JsonPath.<String>read(created, "$.id"));

        mvc.perform(get("/api/v1/businesses/{id}/customers", owner.businessId()).param("owing", "true").param("sort", "DEBT_HIGH").cookie(stocker))
                .andExpect(status().isForbidden());
        search(stocker, owner, "").andExpect(status().isForbidden());
    }

    @Test
    void aDocumentBelongsToOneCustomer() throws Exception {
        var owner = registerBusiness();
        create(owner.session(), owner, "{\"name\":{\"firstNames\":\"Juan\"},\"documentType\":\"DNI\",\"documentNumber\":\"45678912\"}").andExpect(status().isCreated());

        create(owner.session(), owner, "{\"name\":{\"firstNames\":\"Otro Juan\"},\"documentType\":\"DNI\",\"documentNumber\":\"45678912\"}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CUSTOMER_DOCUMENT_TAKEN"));
        create(owner.session(), owner, "{\"name\":{\"firstNames\":\"Juan\"},\"phone\":\"123\"}")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("INVALID_PHONE"));
    }

    @Test
    void customersStayInsideTheirBusiness() throws Exception {
        var owner = registerBusiness();
        var stranger = registerBusiness();
        var created = create(owner.session(), owner, "{\"name\":{\"firstNames\":\"Rosa\"}}").andReturn().getResponse().getContentAsString();
        var id = JsonPath.<String>read(created, "$.id");

        search(stranger.session(), stranger, "rosa").andExpect(jsonPath("$", hasSize(0)));
        mvc.perform(get("/api/v1/businesses/{id}/customers/{c}", stranger.businessId(), id).cookie(stranger.session())).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/businesses/{id}/customers/{c}", owner.businessId(), id).cookie(stranger.session())).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/businesses/{id}/customers/{c}", owner.businessId(), UUID.randomUUID()).cookie(owner.session())).andExpect(status().isNotFound());
    }

    @Test
    void aRetriedCreationKeepsOneCustomer() throws Exception {
        var owner = registerBusiness();
        var key = UUID.randomUUID().toString();
        var body = "{\"name\":{\"firstNames\":\"Rosa\"}}";

        for (var attempt = 0; attempt < 2; attempt++) {
            mvc.perform(signed(post("/api/v1/businesses/{id}/customers", owner.businessId()), owner.session()).header("Idempotency-Key", key).content(body))
                    .andExpect(status().isCreated());
        }

        search(owner.session(), owner, "").andExpect(jsonPath("$", hasSize(1)));
    }

    private ResultActions create(Cookie session, Owner owner, String body) throws Exception {
        return mvc.perform(signed(post("/api/v1/businesses/{id}/customers", owner.businessId()), session)
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .content(body));
    }

    private ResultActions update(Cookie session, Owner owner, String id, String body) throws Exception {
        return mvc.perform(signed(put("/api/v1/businesses/{id}/customers/{c}", owner.businessId(), id), session).content(body));
    }

    private ResultActions search(Cookie session, Owner owner, String text) throws Exception {
        return mvc.perform(get("/api/v1/businesses/{id}/customers", owner.businessId()).param("search", text).cookie(session));
    }

    private String branch(Owner owner) throws Exception {
        var branches = mvc.perform(get("/api/v1/businesses/{id}/branches", owner.businessId()).cookie(owner.session()))
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(branches, "$[0].id");
    }

    private Cookie worker(Owner owner, String template) throws Exception {
        var roles = mvc.perform(get("/api/v1/businesses/{id}/roles", owner.businessId()).cookie(owner.session()))
                .andReturn().getResponse().getContentAsString();
        return workerWithRole(owner, JsonPath.<List<String>>read(roles, "$[?(@.templateCode=='%s')].id".formatted(template)).getFirst());
    }

    private Cookie workerWithRole(Owner owner, String roleId) throws Exception {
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
