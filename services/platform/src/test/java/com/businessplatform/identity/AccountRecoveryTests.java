package com.businessplatform.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.businessplatform.PlatformIntegrationTest;
import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;

class AccountRecoveryTests extends PlatformIntegrationTest {

    private static final Pattern TOKEN = Pattern.compile("token=([A-Za-z0-9_-]+)");
    private static final String NEW_PASSWORD = "otra frase larga y privada";

    @Autowired
    private JdbcTemplate control;

    @Test
    void aConfirmedEmailRecoversTheAccount() throws Exception {
        var owner = registerBusiness();
        var email = confirmEmail(owner);
        var otherDevice = login(owner.phone(), PASSWORD);

        requestReset(owner.phone());
        var token = tokenIn(awaitMail(email));
        confirmReset(token, NEW_PASSWORD).andExpect(status().isNoContent());

        login(owner.phone(), NEW_PASSWORD);
        mvc.perform(get("/api/v1/me").cookie(otherDevice)).andExpect(status().isUnauthorized());
        assertThat(awaitMail(email).subject()).isEqualTo("Tu contraseña fue cambiada");
    }

    @Test
    void aRecoveryLinkWorksOnlyOnce() throws Exception {
        var owner = registerBusiness();
        var email = confirmEmail(owner);
        requestReset(owner.phone());
        var token = tokenIn(awaitMail(email));

        confirmReset(token, NEW_PASSWORD).andExpect(status().isNoContent());

        confirmReset(token, "una tercera frase bastante larga")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_LINK"));
    }

    @Test
    void anExpiredLinkIsRejected() throws Exception {
        var owner = registerBusiness();
        var email = confirmEmail(owner);
        requestReset(owner.phone());
        var token = tokenIn(awaitMail(email));
        control.update("UPDATE account_token SET created_at = now() - interval '2 hours', expires_at = now() - interval '1 hour' WHERE purpose = 'password_reset'");

        confirmReset(token, NEW_PASSWORD).andExpect(status().isBadRequest());
    }

    @Test
    void aWeakPasswordKeepsTheLinkUsable() throws Exception {
        var owner = registerBusiness();
        var email = confirmEmail(owner);
        requestReset(owner.phone());
        var token = tokenIn(awaitMail(email));

        confirmReset(token, "corta").andExpect(status().isUnprocessableContent());

        confirmReset(token, NEW_PASSWORD).andExpect(status().isNoContent());
    }

    @Test
    void theResponseIsTheSameForUnknownPhones() throws Exception {
        requestReset(nextPhone());
    }

    @Test
    void anUnconfirmedEmailReceivesNoRecoveryLink() throws Exception {
        var owner = registerBusiness();
        var email = uniqueEmail();
        changeEmail(owner, email, PASSWORD).andExpect(status().isAccepted());
        awaitMail(email);

        requestReset(owner.phone());

        assertThat(mailArrives(email)).isFalse();
    }

    @Test
    void changingTheEmailRequiresTheCurrentPassword() throws Exception {
        var owner = registerBusiness();

        changeEmail(owner, uniqueEmail(), "una contraseña equivocada").andExpect(status().isUnauthorized());
    }

    @Test
    void recoveryLinksAreLimitedPerHour() throws Exception {
        var owner = registerBusiness();
        var email = confirmEmail(owner);

        for (var attempt = 0; attempt < 3; attempt++) {
            requestReset(owner.phone());
            awaitMail(email);
        }
        requestReset(owner.phone());

        assertThat(mailArrives(email)).isFalse();
    }

    @Test
    void linksAreStoredOnlyAsHashes() throws Exception {
        var owner = registerBusiness();
        var email = confirmEmail(owner);
        requestReset(owner.phone());
        var token = tokenIn(awaitMail(email));

        var stored = control.queryForList("SELECT encode(token_hash, 'escape') FROM account_token", String.class);

        assertThat(stored).doesNotContain(token);
    }

    @Test
    void aBusinessCanHelpAWorkerWhoLostAccess() throws Exception {
        var owner = registerBusiness();
        var worker = addWorker(owner, nextPhone());
        var session = login(worker.phone(), worker.password());

        var reset = resetPassword(owner, worker.personId()).andExpect(status().isOk()).andReturn();
        var temporary = JsonPath.<String>read(reset.getResponse().getContentAsString(), "$.temporaryPassword");

        mvc.perform(get("/api/v1/me").cookie(session)).andExpect(status().isUnauthorized());
        var renewed = login(worker.phone(), temporary);
        mvc.perform(get("/api/v1/me").cookie(renewed)).andExpect(jsonPath("$.mustChangePassword").value(true));
    }

    @Test
    void aBusinessCannotTakeOverAnAccountUsedElsewhere() throws Exception {
        var first = registerBusiness();
        var second = registerBusiness();
        var phone = nextPhone();
        var worker = addWorker(first, phone);
        addWorker(second, phone);

        resetPassword(first, worker.personId())
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ACCOUNT_SHARED"));
        login(phone, worker.password());
    }

    @Test
    void anOwnersPasswordCannotBeResetByTheBusiness() throws Exception {
        var owner = registerBusiness();
        var ownerId = control.queryForObject("SELECT id FROM person WHERE phone = ?", UUID.class, owner.phone());

        resetPassword(owner, ownerId.toString())
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("RESET_NOT_ALLOWED"));
    }

    private record Worker(String personId, String phone, String password) {}

    private String confirmEmail(Owner owner) throws Exception {
        var email = uniqueEmail();
        changeEmail(owner, email, PASSWORD).andExpect(status().isAccepted());
        mvc.perform(post("/api/v1/auth/email/verify")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"%s\"}".formatted(tokenIn(awaitMail(email)))))
                .andExpect(status().isNoContent());
        return email;
    }

    private org.springframework.test.web.servlet.ResultActions changeEmail(Owner owner, String email, String password) throws Exception {
        return mvc.perform(signed(post("/api/v1/auth/email"), owner.session())
                .content("{\"email\":\"%s\",\"currentPassword\":\"%s\"}".formatted(email, password)));
    }

    private void requestReset(String phone) throws Exception {
        mvc.perform(post("/api/v1/auth/password-reset/request")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"phone\":\"%s\"}".formatted(phone)))
                .andExpect(status().isAccepted());
    }

    private org.springframework.test.web.servlet.ResultActions confirmReset(String token, String password) throws Exception {
        return mvc.perform(post("/api/v1/auth/password-reset/confirm")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"token\":\"%s\",\"newPassword\":\"%s\"}".formatted(token, password)));
    }

    private org.springframework.test.web.servlet.ResultActions resetPassword(Owner owner, String personId) throws Exception {
        return mvc.perform(signed(post("/api/v1/businesses/{id}/staff/{person}/temporary-password", owner.businessId(), personId), owner.session()));
    }

    private Worker addWorker(Owner owner, String phone) throws Exception {
        var roles = mvc.perform(get("/api/v1/businesses/{id}/roles", owner.businessId()).cookie(owner.session()))
                .andReturn().getResponse().getContentAsString();
        var roleId = JsonPath.<List<String>>read(roles, "$[?(@.templateCode=='CASHIER')].id").getFirst();
        var added = mvc.perform(signed(post("/api/v1/businesses/{id}/staff", owner.businessId()), owner.session())
                        .content("""
                                {"firstNames":"Luis","paternalSurname":"Tineo","maternalSurname":"Rojas","phone":"%s","roleId":"%s","branchIds":[]}
                                """.formatted(phone, roleId)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return new Worker(JsonPath.read(added, "$.staff.personId"), phone, JsonPath.read(added, "$.temporaryPassword"));
    }

    private static String tokenIn(com.businessplatform.identity.MailSender.Mail mail) {
        var matcher = TOKEN.matcher(mail.text());
        assertThat(matcher.find()).isTrue();
        return matcher.group(1);
    }

    private static String uniqueEmail() {
        return "persona-%s@ejemplo.test".formatted(UUID.randomUUID());
    }
}
