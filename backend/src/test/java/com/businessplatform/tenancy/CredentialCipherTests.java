package com.businessplatform.tenancy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Base64;
import org.junit.jupiter.api.Test;

class CredentialCipherTests {

    private final CredentialCipher cipher = new CredentialCipher(
            new TenancyProperties("jdbc:postgresql://localhost/", "admin", "", Base64.getEncoder().encodeToString(new byte[32]), 3, 50, java.time.Duration.ofMinutes(15), 4));

    @Test
    void recoversTheOriginalSecret() {
        var stored = cipher.encrypt("database-secret", "tenant_a");

        assertThat(cipher.decrypt(stored, "tenant_a")).isEqualTo("database-secret");
    }

    @Test
    void encryptingTwiceGivesDifferentResults() {
        assertThat(cipher.encrypt("database-secret", "tenant_a")).isNotEqualTo(cipher.encrypt("database-secret", "tenant_a"));
    }

    @Test
    void aSecretCannotBeMovedToAnotherBusiness() {
        var stored = cipher.encrypt("database-secret", "tenant_a");

        assertThatThrownBy(() -> cipher.decrypt(stored, "tenant_b")).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void tamperingIsDetected() {
        var stored = cipher.encrypt("database-secret", "tenant_a");
        stored[stored.length - 1] ^= 1;

        assertThatThrownBy(() -> cipher.decrypt(stored, "tenant_a")).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void rejectsAKeyOfTheWrongSize() {
        var properties = new TenancyProperties("url", "admin", "", Base64.getEncoder().encodeToString(new byte[16]), 3, 50, java.time.Duration.ofMinutes(15), 4);

        assertThatThrownBy(() -> new CredentialCipher(properties)).isInstanceOf(IllegalStateException.class);
    }
}
