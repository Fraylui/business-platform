package com.businessplatform.identity;

import com.businessplatform.common.ApiException;
import java.security.SecureRandom;
import java.util.Locale;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.stereotype.Component;

/** Length and a blocklist instead of composition rules, with OWASP's minimum Argon2id settings. */
@Component
class PasswordRules {

    private static final int MAXIMUM_LENGTH = 128;
    private static final String TEMPORARY_ALPHABET = "abcdefghjkmnpqrstuvwxyz23456789";
    private static final int TEMPORARY_LENGTH = 16;
    private static final Set<String> COMMON = Set.of(
            "123456789012", "1234567890123", "contraseña123", "contrasena123", "password1234", "qwertyuiop12", "administrador", "peru12345678");

    private final Argon2PasswordEncoder encoder = new Argon2PasswordEncoder(16, 32, 1, 19456, 2);
    private final SecureRandom random = new SecureRandom();
    private final int minimumLength;
    private final String decoyHash;

    PasswordRules(IdentityProperties properties) {
        this.minimumLength = properties.minimumPasswordLength();
        this.decoyHash = encoder.encode("decoy-used-to-keep-login-timing-constant");
    }

    void requireAcceptable(String password, String phone) {
        var length = password.codePointCount(0, password.length());
        if (length < minimumLength || length > MAXIMUM_LENGTH) {
            throw weak("Usa una contraseña de %d a %d caracteres. Puede ser una frase.".formatted(minimumLength, MAXIMUM_LENGTH));
        }
        var normalized = password.toLowerCase(Locale.ROOT);
        if (COMMON.contains(normalized) || normalized.contains(phone) || normalized.chars().distinct().count() < 4) {
            throw weak("Esa contraseña es muy fácil de adivinar. Prueba con una frase que solo tú conozcas.");
        }
    }

    String hash(String password) {
        return encoder.encode(password);
    }

    /** Always performs a full hash check so unknown phones take as long as known ones. */
    boolean matches(String password, String storedHash) {
        return encoder.matches(password, storedHash == null ? decoyHash : storedHash) && storedHash != null;
    }

    String temporaryPassword() {
        var password = new StringBuilder(TEMPORARY_LENGTH);
        for (var index = 0; index < TEMPORARY_LENGTH; index++) {
            password.append(TEMPORARY_ALPHABET.charAt(random.nextInt(TEMPORARY_ALPHABET.length())));
        }
        return password.toString();
    }

    private static ApiException weak(String message) {
        return new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "WEAK_PASSWORD", message);
    }
}
