package com.businessplatform.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.businessplatform.PlatformIntegrationTest;
import com.businessplatform.identity.domain.Totp;
import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

class TwoStepVerificationTests extends PlatformIntegrationTest {

    private static final MovableClock TIME = new MovableClock();

    @TestConfiguration(proxyBeanMethods = false)
    static class ControlledTime {

        @Bean
        @Primary
        Clock controlledClock() {
            return TIME;
        }
    }

    private record Protected(Owner owner, byte[] secret, List<String> recoveryCodes) {}

    @Test
    void activationRequiresThePassword() throws Exception {
        var owner = registerBusiness();

        mvc.perform(signed(post("/api/v1/auth/two-step/setup"), owner.session()).content("{\"currentPassword\":\"una clave equivocada\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
    }

    @Test
    void aWrongCodeDoesNotActivateIt() throws Exception {
        var owner = registerBusiness();
        setup(owner);

        confirm(owner, "000000").andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("INVALID_TWO_STEP_CODE"));

        mvc.perform(get("/api/v1/me").cookie(owner.session())).andExpect(jsonPath("$.twoStepEnabled").value(false));
        passwordStep(owner).andExpect(status().isNoContent());
    }

    @Test
    void activationGivesTenRecoveryCodes() throws Exception {
        var account = activate();

        assertThat(account.recoveryCodes()).hasSize(10);
        mvc.perform(get("/api/v1/me").cookie(account.owner().session())).andExpect(jsonPath("$.twoStepEnabled").value(true));
    }

    @Test
    void activationClosesOtherSessions() throws Exception {
        var owner = registerBusiness();
        var other = login(owner.phone(), PASSWORD);
        var secret = setup(owner);

        confirm(owner, currentCode(secret)).andExpect(status().isOk());

        mvc.perform(get("/api/v1/me").cookie(other)).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/me").cookie(owner.session())).andExpect(status().isOk());
    }

    @Test
    void thePasswordAloneNoLongerOpensASession() throws Exception {
        var account = activate();

        var response = passwordStep(account.owner()).andExpect(status().isAccepted()).andReturn().getResponse();

        assertThat(response.getHeaders("Set-Cookie")).noneMatch(cookie -> cookie.startsWith(SESSION_COOKIE));
    }

    @Test
    void aCorrectCodeOpensTheSession() throws Exception {
        var account = activate();
        nextStep();

        var session = sessionFrom(secondStep(challenge(account), currentCode(account.secret()))
                .andExpect(status().isNoContent())
                .andReturn().getResponse().getHeaders("Set-Cookie"));

        mvc.perform(get("/api/v1/me").cookie(session)).andExpect(status().isOk());
    }

    @Test
    void aCodeWorksOnlyOnce() throws Exception {
        var account = activate();
        nextStep();
        var code = currentCode(account.secret());
        secondStep(challenge(account), code).andExpect(status().isNoContent());

        secondStep(challenge(account), code).andExpect(status().isUnauthorized());
    }

    @Test
    void simultaneousRequestsCannotUseTheSameCode() throws Exception {
        var account = activate();
        nextStep();
        var code = currentCode(account.secret());
        var token = challenge(account);
        Callable<Integer> attempt = () -> secondStep(token, code).andReturn().getResponse().getStatus();

        try (var executor = Executors.newFixedThreadPool(4)) {
            var answers = executor.invokeAll(List.of(attempt, attempt, attempt, attempt));
            var accepted = 0;
            for (var answer : answers) {
                accepted += answer.get() == 204 ? 1 : 0;
            }
            assertThat(accepted).isEqualTo(1);
        }
    }

    @Test
    void aRecoveryCodeWorksOnlyOnce() throws Exception {
        var account = activate();
        var code = account.recoveryCodes().getFirst();

        secondStep(challenge(account), code.toLowerCase().replace("-", " ")).andExpect(status().isNoContent());

        secondStep(challenge(account), code).andExpect(status().isUnauthorized());
    }

    @Test
    void repeatedFailuresLockTheSecondStep() throws Exception {
        var account = activate();
        nextStep();
        var token = challenge(account);
        for (var attempt = 0; attempt < 4; attempt++) {
            secondStep(token, "000000").andExpect(status().isUnauthorized());
        }
        secondStep(token, "000000").andExpect(status().isTooManyRequests()).andExpect(jsonPath("$.code").value("TWO_STEP_LOCKED"));

        secondStep(token, currentCode(account.secret())).andExpect(status().isTooManyRequests());

        TIME.advance(Duration.ofMinutes(14));
        secondStep(challenge(account), currentCode(account.secret())).andExpect(status().isTooManyRequests());

        TIME.advance(Duration.ofMinutes(1).plusSeconds(1));
        secondStep(challenge(account), currentCode(account.secret())).andExpect(status().isNoContent());
    }

    @Test
    void anExpiredChallengeIsRejected() throws Exception {
        var account = activate();
        var token = challenge(account);

        TIME.advance(Duration.ofMinutes(6));

        secondStep(token, currentCode(account.secret())).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("TWO_STEP_EXPIRED"));
    }

    @Test
    void anInventedChallengeIsRejected() throws Exception {
        secondStep("challenge-that-does-not-exist", "123456").andExpect(status().isUnauthorized());
    }

    @Test
    void disablingRequiresPasswordAndCode() throws Exception {
        var account = activate();
        var session = account.owner().session();
        nextStep();

        disable(session, "una clave equivocada", currentCode(account.secret())).andExpect(status().isUnauthorized());
        disable(session, PASSWORD, "000000").andExpect(status().isUnauthorized());
        disable(session, PASSWORD, currentCode(account.secret())).andExpect(status().isNoContent());

        passwordStep(account.owner()).andExpect(status().isNoContent());
    }

    @Test
    void secretsAreNeverStoredReadable() throws Exception {
        var account = activate();

        try (var connection = SERVER.getDatabase("postgres", "control").getConnection();
                var statement = connection.prepareStatement("""
                        SELECT s.encrypted_secret FROM two_step_secret s JOIN person p ON p.id = s.person_id WHERE p.phone = ?
                        """)) {
            statement.setString(1, account.owner().phone());
            try (var row = statement.executeQuery()) {
                assertThat(row.next()).isTrue();
                assertThat(row.getBytes(1)).isNotEqualTo(account.secret()).hasSizeGreaterThan(account.secret().length);
            }
        }
    }

    private Protected activate() throws Exception {
        var owner = registerBusiness();
        var secret = setup(owner);
        var answer = confirm(owner, currentCode(secret)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return new Protected(owner, secret, JsonPath.read(answer, "$.recoveryCodes"));
    }

    private byte[] setup(Owner owner) throws Exception {
        var answer = mvc.perform(signed(post("/api/v1/auth/two-step/setup"), owner.session())
                        .content("{\"currentPassword\":\"%s\"}".formatted(PASSWORD)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.setupUri").isNotEmpty())
                .andReturn().getResponse().getContentAsString();
        return decodeBase32(JsonPath.read(answer, "$.secret"));
    }

    private ResultActions confirm(Owner owner, String code) throws Exception {
        return mvc.perform(signed(post("/api/v1/auth/two-step/confirm"), owner.session()).content("{\"code\":\"%s\"}".formatted(code)));
    }

    private ResultActions disable(Cookie session, String password, String code) throws Exception {
        return mvc.perform(signed(post("/api/v1/auth/two-step/disable"), session)
                .content("{\"currentPassword\":\"%s\",\"code\":\"%s\"}".formatted(password, code)));
    }

    private ResultActions passwordStep(Owner owner) throws Exception {
        return mvc.perform(post("/api/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"phone\":\"%s\",\"password\":\"%s\"}".formatted(owner.phone(), PASSWORD)));
    }

    private String challenge(Protected account) throws Exception {
        var answer = passwordStep(account.owner()).andExpect(status().isAccepted()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(answer, "$.challengeToken");
    }

    private ResultActions secondStep(String token, String code) throws Exception {
        return mvc.perform(post("/api/v1/auth/login/two-step")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"challengeToken\":\"%s\",\"code\":\"%s\"}".formatted(token, code)));
    }

    private static String currentCode(byte[] secret) {
        return Totp.code(secret, Totp.stepAt(TIME.instant()));
    }

    private static void nextStep() {
        TIME.advance(Duration.ofSeconds(30));
    }

    private static byte[] decodeBase32(String text) {
        var alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
        var bytes = new byte[text.length() * 5 / 8];
        var buffer = 0;
        var bits = 0;
        var index = 0;
        for (var character : text.toCharArray()) {
            buffer = (buffer << 5) | alphabet.indexOf(character);
            bits += 5;
            if (bits >= 8) {
                bits -= 8;
                bytes[index++] = (byte) (buffer >> bits);
                buffer &= (1 << bits) - 1;
            }
        }
        return bytes;
    }

    private static final class MovableClock extends Clock {

        private volatile Instant now = Instant.now();

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public Instant instant() {
            return now;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }
    }
}
