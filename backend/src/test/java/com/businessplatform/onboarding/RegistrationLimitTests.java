package com.businessplatform.onboarding;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.businessplatform.PlatformIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

class RegistrationLimitTests extends PlatformIntegrationTest {

    @DynamicPropertySource
    static void noRegistrationsAllowed(DynamicPropertyRegistry registry) {
        registry.add("platform.onboarding.maximum-registrations-per-hour", () -> 0);
    }

    @Test
    void registrationsStopAtTheHourlyCeiling() throws Exception {
        mvc.perform(post("/api/v1/onboarding/businesses")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registration(nextPhone(), PASSWORD)))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("REGISTRATION_BUSY"));
    }
}
