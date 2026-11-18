package com.businessplatform.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.businessplatform.PlatformIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;

class AuthenticationTests extends PlatformIntegrationTest {

    @Autowired
    private JdbcTemplate control;

    @Test
    void aCorrectPasswordOpensASession() throws Exception {
        var owner = registerBusiness();

        var session = login(owner.phone(), PASSWORD);

        mvc.perform(get("/api/v1/me").cookie(session)).andExpect(status().isOk());
    }

    @Test
    void failedLoginsNeverRevealWhetherThePhoneExists() throws Exception {
        var owner = registerBusiness();

        var wrongPassword = attemptLogin(owner.phone(), "contraseña equivocada");
        var unknownPhone = attemptLogin(nextPhone(), "contraseña equivocada");

        assertThat(wrongPassword).isEqualTo(unknownPhone);
    }

    @Test
    void repeatedFailuresLockTheAccountEvenForTheRightPassword() throws Exception {
        var owner = registerBusiness();

        for (var attempt = 0; attempt < 5; attempt++) {
            attemptLogin(owner.phone(), "contraseña equivocada");
        }

        assertThat(attemptLogin(owner.phone(), PASSWORD)).startsWith("401");
    }

    @Test
    void logoutEndsTheSessionOnTheServer() throws Exception {
        var owner = registerBusiness();

        mvc.perform(signed(post("/api/v1/auth/logout"), owner.session())).andExpect(status().isNoContent());

        mvc.perform(get("/api/v1/me").cookie(owner.session())).andExpect(status().isUnauthorized());
    }

    @Test
    void stateChangesRequireACsrfToken() throws Exception {
        var owner = registerBusiness();

        mvc.perform(post("/api/v1/auth/logout").cookie(owner.session())).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/me").cookie(owner.session())).andExpect(status().isOk());
    }

    @Test
    void secretsAreNeverStoredInReadableForm() throws Exception {
        var owner = registerBusiness();

        var hash = control.queryForObject(
                "SELECT c.password_hash FROM person_credential c JOIN person p ON p.id = c.person_id WHERE p.phone = ?",
                String.class,
                owner.phone());
        var tokenHash = control.queryForObject(
                "SELECT s.token_hash FROM auth_session s JOIN person p ON p.id = s.person_id WHERE p.phone = ? LIMIT 1",
                byte[].class,
                owner.phone());

        assertThat(hash).startsWith("$argon2id$v=19$m=19456,t=2,p=1$").doesNotContain(PASSWORD);
        assertThat(tokenHash).hasSize(32);
        assertThat(new String(tokenHash, java.nio.charset.StandardCharsets.ISO_8859_1)).isNotEqualTo(owner.session().getValue());
    }

    @Test
    void changingThePasswordClosesOtherSessions() throws Exception {
        var owner = registerBusiness();
        var otherDevice = login(owner.phone(), PASSWORD);

        mvc.perform(signed(post("/api/v1/auth/password"), owner.session())
                        .content("{\"currentPassword\":\"%s\",\"newPassword\":\"otra frase larga y segura\"}".formatted(PASSWORD)))
                .andExpect(status().isNoContent());

        mvc.perform(get("/api/v1/me").cookie(otherDevice)).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/me").cookie(owner.session())).andExpect(status().isOk());
        login(owner.phone(), "otra frase larga y segura");
    }

    @Test
    void accessAttemptsStayInTheProtectedHistory() throws Exception {
        var owner = registerBusiness();

        attemptLogin(owner.phone(), "contraseña equivocada");
        login(owner.phone(), PASSWORD);

        var actions = control.queryForList(
                """
                SELECT a.action FROM audit_event a JOIN person p ON p.id = a.actor_id
                WHERE p.phone = ? ORDER BY a.occurred_at
                """,
                String.class,
                owner.phone());
        assertThat(actions).containsExactly("auth.login_failed", "auth.login_succeeded");
    }

    @Test
    void anInvalidSessionTokenIsRejected() throws Exception {
        mvc.perform(get("/api/v1/me").cookie(new jakarta.servlet.http.Cookie(SESSION_COOKIE, "invented-token")))
                .andExpect(status().isUnauthorized());
    }

    private String attemptLogin(String phone, String password) throws Exception {
        var response = mvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"phone\":\"%s\",\"password\":\"%s\"}".formatted(phone, password)))
                .andReturn()
                .getResponse();
        return response.getStatus() + " " + com.jayway.jsonpath.JsonPath.read(response.getContentAsString(), "$.code");
    }
}
