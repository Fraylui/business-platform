package com.businessplatform.identity.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class TotpTests {

    private static final byte[] RFC_SECRET = "12345678901234567890".getBytes(StandardCharsets.US_ASCII);
    private static final Instant NOW = Instant.ofEpochSecond(59);

    @Test
    void producesTheCodesPublishedInRfc6238() {
        assertThat(Totp.code(RFC_SECRET, 1)).isEqualTo("287082");
        assertThat(Totp.code(RFC_SECRET, Totp.stepAt(Instant.ofEpochSecond(1_111_111_109)))).isEqualTo("081804");
        assertThat(Totp.code(RFC_SECRET, Totp.stepAt(Instant.ofEpochSecond(2_000_000_000)))).isEqualTo("279037");
    }

    @Test
    void acceptsTheCurrentAndPreviousStep() {
        assertThat(Totp.match(RFC_SECRET, Totp.code(RFC_SECRET, 1), NOW, null)).hasValue(1);
        assertThat(Totp.match(RFC_SECRET, Totp.code(RFC_SECRET, 0), NOW, null)).hasValue(0);
    }

    @Test
    void rejectsOldAndFutureCodes() {
        var now = Instant.ofEpochSecond(300);

        assertThat(Totp.match(RFC_SECRET, Totp.code(RFC_SECRET, 8), now, null)).isEmpty();
        assertThat(Totp.match(RFC_SECRET, Totp.code(RFC_SECRET, 11), now, null)).isEmpty();
    }

    @Test
    void neverAcceptsAStepThatWasAlreadyUsed() {
        assertThat(Totp.match(RFC_SECRET, Totp.code(RFC_SECRET, 1), NOW, 1L)).isEmpty();
        assertThat(Totp.match(RFC_SECRET, Totp.code(RFC_SECRET, 0), NOW, 1L)).isEmpty();
    }

    @Test
    void encodesBase32AsDefinedInRfc4648() {
        assertThat(Totp.base32("foobar".getBytes(StandardCharsets.US_ASCII))).isEqualTo("MZXW6YTBOI");
    }

    @Test
    void recoveryCodesAreUniqueAndEasyToType() {
        var codes = RecoveryCodes.generate();

        assertThat(codes).hasSize(10).doesNotHaveDuplicates().allMatch(code -> code.matches("^[A-Z2-7]{4}(-[A-Z2-7]{1,4})+$"));
        assertThat(RecoveryCodes.normalize(" abcd-ef 23 ")).isEqualTo("ABCDEF23");
    }
}
