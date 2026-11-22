package com.businessplatform.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.businessplatform.PlatformIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.ResultActions;

class RequestProtectionTests extends PlatformIntegrationTest {

    private static final int SENSITIVE_LIMIT = 3;
    private static final int GENERAL_LIMIT = 5;

    @DynamicPropertySource
    static void lowLimits(DynamicPropertyRegistry registry) {
        registry.add("platform.rate-limit.sensitive-per-minute", () -> SENSITIVE_LIMIT);
        registry.add("platform.rate-limit.general-per-minute", () -> GENERAL_LIMIT);
        registry.add("platform.rate-limit.client-ip-header", () -> "X-Forwarded-For");
    }

    @Test
    void aHugeBodyIsRefusedBeforeItIsRead() throws Exception {
        mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).content(new byte[(int) RequestSizeFilter.LIMIT_BYTES + 1]))
                .andExpect(status().isPayloadTooLarge())
                .andExpect(jsonPath("$.code").value("REQUEST_TOO_LARGE"));
    }

    @Test
    void repeatedLoginsFromOneAddressAreStopped() throws Exception {
        for (var attempt = 0; attempt < SENSITIVE_LIMIT; attempt++) {
            login("198.51.100.10").andExpect(status().isUnauthorized());
        }

        login("198.51.100.10")
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"))
                .andExpect(jsonPath("$.code").value("RATE_LIMITED"));
    }

    @Test
    void oneAddressDoesNotBlockAnother() throws Exception {
        for (var attempt = 0; attempt <= SENSITIVE_LIMIT; attempt++) {
            login("198.51.100.20");
        }

        login("198.51.100.21").andExpect(status().isUnauthorized());
    }

    @Test
    void addressesInventedByTheCallerDoNotDodgeTheLimit() throws Exception {
        for (var attempt = 0; attempt < SENSITIVE_LIMIT; attempt++) {
            login("203.0.113.%d, 198.51.100.60".formatted(attempt)).andExpect(status().isUnauthorized());
        }

        login("203.0.113.99, 198.51.100.60").andExpect(status().isTooManyRequests());
    }

    @Test
    void theGeneralLimitProtectsEveryApiRoute() throws Exception {
        for (var attempt = 0; attempt < GENERAL_LIMIT; attempt++) {
            mvc.perform(get("/api/v1/me").header("X-Forwarded-For", "198.51.100.30")).andExpect(status().isUnauthorized());
        }

        mvc.perform(get("/api/v1/me").header("X-Forwarded-For", "198.51.100.30")).andExpect(status().isTooManyRequests());
    }

    @Test
    void healthChecksAreNeverLimited() throws Exception {
        for (var attempt = 0; attempt < GENERAL_LIMIT * 2; attempt++) {
            mvc.perform(get("/actuator/health").header("X-Forwarded-For", "198.51.100.40")).andExpect(status().isOk());
        }
    }

    @Test
    void everyResponseCarriesATraceableCode() throws Exception {
        var response = mvc.perform(get("/actuator/health")).andReturn().getResponse();

        assertThat(response.getHeader("X-Request-Id")).hasSizeGreaterThanOrEqualTo(16);
    }

    @Test
    void aValidCodeFromTheCallerIsKept() throws Exception {
        mvc.perform(get("/actuator/health").header("X-Request-Id", "caller-request-0123456789"))
                .andExpect(header().string("X-Request-Id", "caller-request-0123456789"));
    }

    @Test
    void anUnsafeCodeFromTheCallerIsReplaced() throws Exception {
        var unsafe = "bad code\" injected";

        var response = mvc.perform(get("/actuator/health").header("X-Request-Id", unsafe)).andReturn().getResponse();

        assertThat(response.getHeader("X-Request-Id")).isNotEqualTo(unsafe);
    }

    @Test
    void errorsTellTheUserWhichCodeToReport() throws Exception {
        var response = login("198.51.100.50").andExpect(status().isUnauthorized()).andReturn().getResponse();

        assertThat(response.getContentAsString()).contains(response.getHeader("X-Request-Id"));
    }

    private ResultActions login(String address) throws Exception {
        return mvc.perform(post("/api/v1/auth/login")
                .header("X-Forwarded-For", address)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"phone\":\"%s\",\"password\":\"una clave equivocada\"}".formatted(nextPhone())));
    }
}
