package com.businessplatform.identity.domain;

import com.businessplatform.common.DomainException;
import java.security.SecureRandom;
import java.util.Locale;
import java.util.Set;

/** Length and a blocklist instead of composition rules, as OWASP recommends. */
public final class PasswordPolicy {

    private static final int MAXIMUM_LENGTH = 128;
    private static final int MINIMUM_DISTINCT_CHARACTERS = 4;
    private static final int TEMPORARY_LENGTH = 16;
    private static final String TEMPORARY_ALPHABET = "abcdefghjkmnpqrstuvwxyz23456789";
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final Set<String> COMMON = Set.of(
            "123456789012", "1234567890123", "contraseña123", "contrasena123", "password1234", "qwertyuiop12", "administrador", "peru12345678");

    private final int minimumLength;

    public PasswordPolicy(int minimumLength) {
        this.minimumLength = minimumLength;
    }

    public void requireAcceptable(String password, String phone) {
        var length = password.codePointCount(0, password.length());
        if (length < minimumLength || length > MAXIMUM_LENGTH) {
            throw weak("Usa una contraseña de %d a %d caracteres. Puede ser una frase.".formatted(minimumLength, MAXIMUM_LENGTH));
        }
        var normalized = password.toLowerCase(Locale.ROOT);
        var tooSimple = normalized.chars().distinct().count() < MINIMUM_DISTINCT_CHARACTERS;
        if (COMMON.contains(normalized) || normalized.contains(phone) || tooSimple) {
            throw weak("Esa contraseña es muy fácil de adivinar. Prueba con una frase que solo tú conozcas.");
        }
    }

    public static String temporaryPassword() {
        var password = new StringBuilder(TEMPORARY_LENGTH);
        for (var index = 0; index < TEMPORARY_LENGTH; index++) {
            password.append(TEMPORARY_ALPHABET.charAt(RANDOM.nextInt(TEMPORARY_ALPHABET.length())));
        }
        return password.toString();
    }

    private static DomainException weak(String message) {
        return new DomainException(DomainException.Kind.UNPROCESSABLE, "WEAK_PASSWORD", message);
    }
}
