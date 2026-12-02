package com.businessplatform.onboarding;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.businessplatform.PlatformIntegrationTest;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;

class BusinessIsolationTests extends PlatformIntegrationTest {

    @Autowired
    private JdbcTemplate control;

    @Test
    void registrationPreparesAReadyToUseBusiness() throws Exception {
        var owner = registerBusiness();

        mvc.perform(get("/api/v1/me").cookie(owner.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.person.firstNames").value("Ana María"))
                .andExpect(jsonPath("$.person.paternalSurname").value("Quispe"))
                .andExpect(jsonPath("$.businesses", hasSize(1)));
        mvc.perform(get("/api/v1/businesses/{id}/roles", owner.businessId()).cookie(owner.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(10)));
        mvc.perform(get("/api/v1/businesses/{id}/branches", owner.businessId()).cookie(owner.session()))
                .andExpect(jsonPath("$[0].name").value("Principal"));
        mvc.perform(get("/api/v1/businesses/{id}/access", owner.businessId()).cookie(owner.session()))
                .andExpect(jsonPath("$.owner").value(true))
                .andExpect(jsonPath("$.permissions.SUBSCRIPTION_MANAGE").value("ALL"));
    }

    @Test
    void sessionCookieIsProtected() throws Exception {
        var result = mvc.perform(post("/api/v1/onboarding/businesses")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registration(nextPhone(), PASSWORD)))
                .andExpect(status().isCreated())
                .andExpect(cookie().httpOnly(SESSION_COOKIE, true))
                .andExpect(cookie().secure(SESSION_COOKIE, true))
                .andExpect(cookie().sameSite(SESSION_COOKIE, "Strict"))
                .andReturn();

        assertThat(result.getResponse().getHeaders("Set-Cookie"))
                .filteredOn(header -> header.startsWith(SESSION_COOKIE))
                .singleElement()
                .satisfies(header -> assertThat(header).contains("Path=/").doesNotContain("Domain"));
    }

    @Test
    void ownersCannotReachAnotherBusiness() throws Exception {
        var first = registerBusiness();
        var second = registerBusiness();

        for (var path : new String[] {"access", "branches", "roles", "staff"}) {
            mvc.perform(get("/api/v1/businesses/{id}/" + path, second.businessId()).cookie(first.session()))
                    .andExpect(status().isNotFound());
        }
    }

    @Test
    void unknownBusinessLooksTheSameAsAForeignOne() throws Exception {
        var owner = registerBusiness();

        mvc.perform(get("/api/v1/businesses/{id}/access", UUID.randomUUID()).cookie(owner.session()))
                .andExpect(status().isNotFound());
    }

    @Test
    void databaseCredentialsCannotCrossBusinesses() throws Exception {
        var first = registerBusiness();
        var second = registerBusiness();
        var firstRole = roleOf(first.businessId());

        try (var own = connect(databaseOf(first.businessId()), firstRole)) {
            assertThat(own.isValid(2)).isTrue();
        }
        assertThatThrownBy(() -> connect(databaseOf(second.businessId()), firstRole))
                .isInstanceOfSatisfying(SQLException.class, BusinessIsolationTests::assertPermissionDenied);
        assertThatThrownBy(() -> connect("control", firstRole))
                .isInstanceOfSatisfying(SQLException.class, BusinessIsolationTests::assertPermissionDenied);
    }

    private static void assertPermissionDenied(SQLException exception) {
        assertThat(exception.getSQLState()).isEqualTo("42501");
    }

    @Test
    void databasePasswordsAreEncryptedAtRest() throws Exception {
        var owner = registerBusiness();

        var stored = control.queryForObject("SELECT encrypted_password FROM tenant WHERE id = ?", byte[].class, owner.businessId());

        assertThat(stored).hasSizeGreaterThan(28);
        assertThat(new String(stored, java.nio.charset.StandardCharsets.ISO_8859_1)).doesNotContain("tenant_");
    }

    @Test
    void rejectedRegistrationLeavesNothingBehind() throws Exception {
        var phone = nextPhone();

        mvc.perform(post("/api/v1/onboarding/businesses")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registration(phone, "corta")))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("WEAK_PASSWORD"));

        assertThat(control.queryForObject("SELECT count(*) FROM person WHERE phone = ?", Integer.class, phone)).isZero();
    }

    @Test
    void aPhoneCanOnlyRegisterOnce() throws Exception {
        var owner = registerBusiness();

        mvc.perform(post("/api/v1/onboarding/businesses")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registration(owner.phone(), PASSWORD)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PHONE_ALREADY_REGISTERED"));
    }

    private String roleOf(UUID businessId) {
        return control.queryForObject("SELECT database_role FROM tenant WHERE id = ?", String.class, businessId);
    }

    private String databaseOf(UUID businessId) {
        return control.queryForObject("SELECT database_name FROM tenant WHERE id = ?", String.class, businessId);
    }

    private static java.sql.Connection connect(String database, String role) throws SQLException {
        return DriverManager.getConnection("jdbc:postgresql://localhost:%d/%s".formatted(SERVER.getPort(), database), role, "");
    }
}
