package com.businessplatform.setup;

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

/** The quick-start list marks each step when the business really did it, not when someone clicks. */
class SetupApiTests extends PlatformIntegrationTest {

    private static final String NEW_PASSWORD = "otra frase larga y segura";

    @Test
    void eachStepIsDoneWhenTheBusinessDoesIt() throws Exception {
        var owner = registerBusiness();
        setup(owner, owner.session())
                .andExpect(jsonPath("$.products").value(false))
                .andExpect(jsonPath("$.firstSale").value(false))
                .andExpect(jsonPath("$.cash").value(false))
                .andExpect(jsonPath("$.team").value(false))
                .andExpect(jsonPath("$.dismissed").value(false));

        var created = mvc.perform(signed(post("/api/v1/businesses/{id}/products", owner.businessId()), owner.session())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content("""
                                {"kind":"PRODUCT","name":"Agua","unit":"UNIT","tracking":"NONE","requiresPrescription":false,
                                 "presentations":[{"name":"Unidad","factor":1000,"priceCents":150}]}
                                """))
                .andReturn().getResponse().getContentAsString();
        var productId = JsonPath.<String>read(created, "$.id");
        setup(owner, owner.session()).andExpect(jsonPath("$.products").value(false));
        mvc.perform(signed(post("/api/v1/businesses/{id}/stock-movements", owner.businessId()), owner.session())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content("{\"productId\":\"%s\",\"branchId\":\"%s\",\"action\":\"OPENING\",\"quantity\":5000}".formatted(productId, branch(owner))))
                .andExpect(status().isCreated());
        var detail = mvc.perform(get("/api/v1/businesses/{id}/products/{p}", owner.businessId(), productId).cookie(owner.session()))
                .andReturn().getResponse().getContentAsString();
        mvc.perform(signed(post("/api/v1/businesses/{id}/sales", owner.businessId()), owner.session())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content("{\"branchId\":\"%s\",\"payment\":{\"method\":\"CASH\"},\"lines\":[{\"productId\":\"%s\",\"presentationId\":\"%s\",\"quantity\":1000,\"seenPriceCents\":150}]}"
                                .formatted(branch(owner), productId, JsonPath.<String>read(detail, "$.presentations[0].id"))))
                .andExpect(status().isCreated());
        mvc.perform(signed(put("/api/v1/businesses/{id}/branches/{b}/cash-mode", owner.businessId(), branch(owner)), owner.session()).content("{\"mode\":\"SHARED\"}"))
                .andExpect(status().isNoContent());

        setup(owner, owner.session())
                .andExpect(jsonPath("$.products").value(true))
                .andExpect(jsonPath("$.firstSale").value(true))
                .andExpect(jsonPath("$.cash").value(true))
                .andExpect(jsonPath("$.team").value(false));

        change(owner, owner.session(), "{\"worksAlone\":true}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.team").value(true))
                .andExpect(jsonPath("$.worksAlone").value(true));
        change(owner, owner.session(), "{\"dismissed\":true}")
                .andExpect(jsonPath("$.dismissed").value(true))
                .andExpect(jsonPath("$.worksAlone").value(true));
    }

    @Test
    void theOwnerCanSayTheRegisterModeSuitsThemAndATeamMemberCountsAsATeam() throws Exception {
        var owner = registerBusiness();
        change(owner, owner.session(), "{\"cashConfirmed\":true}").andExpect(jsonPath("$.cash").value(true));
        var cashier = worker(owner, "CASHIER");

        setup(owner, owner.session()).andExpect(jsonPath("$.team").value(true));
        setup(owner, cashier).andExpect(status().isForbidden());
        change(owner, cashier, "{\"dismissed\":true}").andExpect(status().isForbidden());
    }

    private ResultActions setup(Owner owner, Cookie session) throws Exception {
        return mvc.perform(get("/api/v1/businesses/{id}/setup", owner.businessId()).cookie(session));
    }

    private ResultActions change(Owner owner, Cookie session, String body) throws Exception {
        return mvc.perform(signed(put("/api/v1/businesses/{id}/setup", owner.businessId()), session).content(body));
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
