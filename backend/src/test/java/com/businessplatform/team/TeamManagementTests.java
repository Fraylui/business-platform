package com.businessplatform.team;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.businessplatform.PlatformIntegrationTest;
import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;

class TeamManagementTests extends PlatformIntegrationTest {

    private static final String WORKER_PASSWORD = "frase del trabajador nueva";

    private record Worker(String personId, Cookie session) {}

    @Test
    void anInvitedWorkerMustReplaceTheTemporaryPassword() throws Exception {
        var owner = registerBusiness();
        var phone = nextPhone();
        var added = addStaff(owner, phone, "CASHIER");
        var temporary = JsonPath.<String>read(added, "$.temporaryPassword");
        var session = login(phone, temporary);

        mvc.perform(get("/api/v1/businesses/{id}/access", owner.businessId()).cookie(session))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("PASSWORD_CHANGE_REQUIRED"));

        changePassword(session, temporary);

        mvc.perform(get("/api/v1/businesses/{id}/access", owner.businessId()).cookie(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.owner").value(false))
                .andExpect(jsonPath("$.permissions.SALES_SELL").value("BRANCH"))
                .andExpect(jsonPath("$.limits.DISCOUNT_PERCENT").value(5));
    }

    @Test
    void teamScreensKeepWorkingWhenRequestsArriveTogether() throws Exception {
        var owner = registerBusiness();
        var requests = new ArrayList<Callable<Integer>>();
        for (var index = 0; index < 12; index++) {
            var path = index % 2 == 0 ? "staff" : "roles";
            requests.add(() -> mvc.perform(get("/api/v1/businesses/{id}/" + path, owner.businessId()).cookie(owner.session()))
                    .andReturn().getResponse().getStatus());
        }

        try (var executor = Executors.newFixedThreadPool(6)) {
            for (var result : executor.invokeAll(requests)) {
                assertThat(result.get()).isEqualTo(200);
            }
        }
    }

    @Test
    void aCashierCannotManageTheTeam() throws Exception {
        var owner = registerBusiness();
        var cashier = activeWorker(owner, "CASHIER");

        mvc.perform(get("/api/v1/businesses/{id}/staff", owner.businessId()).cookie(cashier.session()))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/businesses/{id}/roles", owner.businessId()).cookie(cashier.session()))
                .andExpect(status().isForbidden());
    }

    @Test
    void aRemovedWorkerLosesAccessImmediately() throws Exception {
        var owner = registerBusiness();
        var cashier = activeWorker(owner, "CASHIER");

        mvc.perform(signed(delete("/api/v1/businesses/{id}/staff/{person}", owner.businessId(), cashier.personId()), owner.session()))
                .andExpect(status().isNoContent());

        mvc.perform(get("/api/v1/businesses/{id}/access", owner.businessId()).cookie(cashier.session()))
                .andExpect(status().isNotFound());
        var staff = mvc.perform(get("/api/v1/businesses/{id}/staff", owner.businessId()).cookie(owner.session()))
                .andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<List<String>>read(staff, "$[?(@.status=='revoked')].personId")).contains(cashier.personId());
    }

    @Test
    void theLastOwnerCannotBeRemovedOrDemoted() throws Exception {
        var owner = registerBusiness();
        var ownerId = JsonPath.<String>read(
                mvc.perform(get("/api/v1/me").cookie(owner.session())).andReturn().getResponse().getContentAsString(), "$.person.id");

        mvc.perform(signed(delete("/api/v1/businesses/{id}/staff/{person}", owner.businessId(), ownerId), owner.session()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("LAST_OWNER"));
        mvc.perform(signed(put("/api/v1/businesses/{id}/staff/{person}/assignment", owner.businessId(), ownerId), owner.session())
                        .content("{\"roleId\":\"%s\",\"branchIds\":[]}".formatted(roleId(owner, "CASHIER"))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("LAST_OWNER"));
    }

    @Test
    void administratorsCannotGainOrGrantOwnerPower() throws Exception {
        var owner = registerBusiness();
        var admin = activeWorker(owner, "ADMINISTRATOR");
        var ownerId = JsonPath.<String>read(
                mvc.perform(get("/api/v1/me").cookie(owner.session())).andReturn().getResponse().getContentAsString(), "$.person.id");

        mvc.perform(signed(put("/api/v1/businesses/{id}/staff/{person}/assignment", owner.businessId(), admin.personId()), admin.session())
                        .content("{\"roleId\":\"%s\",\"branchIds\":[]}".formatted(roleId(owner, "OWNER"))))
                .andExpect(status().isForbidden());
        mvc.perform(signed(delete("/api/v1/businesses/{id}/staff/{person}", owner.businessId(), ownerId), admin.session()))
                .andExpect(status().isForbidden());
        mvc.perform(signed(post("/api/v1/businesses/{id}/roles", owner.businessId()), admin.session())
                        .content(role("Exportador", "DATA_EXPORT")))
                .andExpect(status().isForbidden());
        mvc.perform(signed(post("/api/v1/businesses/{id}/roles", owner.businessId()), owner.session())
                        .content(role("Cobrador", "SUBSCRIPTION_MANAGE")))
                .andExpect(status().isForbidden());
    }

    @Test
    void assigningARoleCannotGrantMorePowerThanTheManagerHolds() throws Exception {
        var owner = registerBusiness();
        var admin = activeWorker(owner, "ADMINISTRATOR");

        mvc.perform(signed(put("/api/v1/businesses/{id}/staff/{person}/assignment", owner.businessId(), admin.personId()), admin.session())
                        .content("{\"roleId\":\"%s\",\"branchIds\":[]}".formatted(roleId(owner, "ACCOUNTANT"))))
                .andExpect(status().isForbidden());
    }

    @Test
    void aPhoneNumberNeverRevealsAnotherPersonsName() throws Exception {
        var first = registerBusiness();
        var second = registerBusiness();

        var added = addStaff(second, first.phone(), "CASHIER");

        assertThat(JsonPath.<String>read(added, "$.staff.firstNames")).isEqualTo("Luis Alberto");
        assertThat(added).doesNotContain("Ana María");
    }

    @Test
    void ownersCanTailorRolesWithinTheProtectedRules() throws Exception {
        var owner = registerBusiness();
        var created = mvc.perform(signed(post("/api/v1/businesses/{id}/roles", owner.businessId()), owner.session())
                        .content(role("Vendedor de campo", "SALES_SELL")))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        var roleId = JsonPath.<String>read(created, "$.id");

        mvc.perform(signed(post("/api/v1/businesses/{id}/roles", owner.businessId()), owner.session())
                        .content(role("vendedor de CAMPO", "SALES_SELL")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ROLE_NAME_TAKEN"));
        mvc.perform(signed(put("/api/v1/businesses/{id}/roles/{role}", owner.businessId(), roleOwnerId(owner)), owner.session())
                        .content(role("Dueño", "SALES_SELL")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ROLE_PROTECTED"));
        mvc.perform(signed(delete("/api/v1/businesses/{id}/roles/{role}", owner.businessId(), roleId(owner, "CASHIER")), owner.session()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ROLE_PROTECTED"));
        mvc.perform(signed(delete("/api/v1/businesses/{id}/roles/{role}", owner.businessId(), roleId), owner.session()))
                .andExpect(status().isNoContent());
    }

    @Test
    void onePersonCanWorkInTwoBusinessesWithOneAccount() throws Exception {
        var first = registerBusiness();
        var second = registerBusiness();
        var phone = nextPhone();
        var temporary = JsonPath.<String>read(addStaff(first, phone, "CASHIER"), "$.temporaryPassword");
        var reused = addStaff(second, phone, "WAREHOUSE");

        assertThat(JsonPath.<Object>read(reused, "$.temporaryPassword")).isNull();
        var session = login(phone, temporary);
        changePassword(session, temporary);
        mvc.perform(get("/api/v1/businesses/{id}/access", first.businessId()).cookie(session))
                .andExpect(jsonPath("$.permissions.SALES_SELL").value("BRANCH"));
        mvc.perform(get("/api/v1/businesses/{id}/access", second.businessId()).cookie(session))
                .andExpect(jsonPath("$.permissions.STOCK_ADJUST").value("BRANCH"))
                .andExpect(jsonPath("$.permissions.SALES_SELL").doesNotExist());
    }

    private Worker activeWorker(Owner owner, String template) throws Exception {
        var phone = nextPhone();
        var added = addStaff(owner, phone, template);
        var temporary = JsonPath.<String>read(added, "$.temporaryPassword");
        var session = login(phone, temporary);
        changePassword(session, temporary);
        return new Worker(JsonPath.read(added, "$.staff.personId"), session);
    }

    private String addStaff(Owner owner, String phone, String template) throws Exception {
        var body = """
                {"firstNames":"Luis Alberto","paternalSurname":"Tineo","maternalSurname":"Cárdenas",
                 "phone":"%s","roleId":"%s","branchIds":[]}
                """.formatted(phone, roleId(owner, template));
        return mvc.perform(signed(post("/api/v1/businesses/{id}/staff", owner.businessId()), owner.session()).content(body))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
    }

    private void changePassword(Cookie session, String current) throws Exception {
        mvc.perform(signed(post("/api/v1/auth/password"), session)
                        .content("{\"currentPassword\":\"%s\",\"newPassword\":\"%s\"}".formatted(current, WORKER_PASSWORD)))
                .andExpect(status().isNoContent());
    }

    private String roleId(Owner owner, String template) throws Exception {
        var roles = mvc.perform(get("/api/v1/businesses/{id}/roles", owner.businessId()).cookie(owner.session()))
                .andReturn().getResponse().getContentAsString();
        return JsonPath.<List<String>>read(roles, "$[?(@.templateCode=='%s')].id".formatted(template)).getFirst();
    }

    private String roleOwnerId(Owner owner) throws Exception {
        return roleId(owner, "OWNER");
    }

    private static String role(String name, String permission) {
        return "{\"name\":\"%s\",\"permissions\":[{\"permission\":\"%s\",\"scope\":\"ALL\"}],\"limits\":{}}".formatted(name, permission);
    }
}
