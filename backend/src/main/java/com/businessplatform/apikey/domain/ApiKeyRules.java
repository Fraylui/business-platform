package com.businessplatform.apikey.domain;

import com.businessplatform.apikey.ApiScope;
import com.businessplatform.common.DomainException;
import com.businessplatform.common.DomainException.Kind;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/** The shape of a key, how it is hashed and compared, and what a new key may ask for. */
public final class ApiKeyRules {

    public static final int MAX_ACTIVE = 10;
    public static final int MAX_NAME = 60;
    private static final Pattern KEY = Pattern.compile("^dk_([a-z0-9]{8})_([A-Za-z0-9_-]{43})$");
    private static final String PREFIX_ALPHABET = "abcdefghijklmnopqrstuvwxyz0123456789";

    private ApiKeyRules() {
    }

    /** A key as shown once to the owner, and the prefix used to find it again. */
    public record NewKey(String prefix, String key) {}

    public static NewKey generate(SecureRandom random) {
        var prefix = new StringBuilder();
        for (var index = 0; index < 8; index++) {
            prefix.append(PREFIX_ALPHABET.charAt(random.nextInt(PREFIX_ALPHABET.length())));
        }
        var secret = new byte[32];
        random.nextBytes(secret);
        return new NewKey(prefix.toString(), "dk_" + prefix + "_" + Base64.getUrlEncoder().withoutPadding().encodeToString(secret));
    }

    /** The prefix of a well-formed key, or null for anything else, so malformed input never reaches the database. */
    public static String prefixOf(String presented) {
        if (presented == null) {
            return null;
        }
        var match = KEY.matcher(presented);
        return match.matches() ? match.group(1) : null;
    }

    public static byte[] hash(String key) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(key.getBytes(StandardCharsets.US_ASCII));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is not available", exception);
        }
    }

    /** Compares in constant time, so the time taken says nothing about how much of a guess was right. */
    public static boolean matches(String presented, byte[] storedHash) {
        return MessageDigest.isEqual(hash(presented), storedHash);
    }

    public static String validatedName(String name) {
        var clean = name == null ? "" : name.strip();
        if (clean.isEmpty() || clean.length() > MAX_NAME) {
            throw invalid("Ponle un nombre de hasta %d letras, como \"Contabilidad\".".formatted(MAX_NAME));
        }
        return clean;
    }

    public static Set<ApiScope> validatedScopes(List<ApiScope> scopes) {
        if (scopes == null || scopes.isEmpty() || scopes.contains(null)) {
            throw invalid("Elige qué podrá leer la llave.");
        }
        return EnumSet.copyOf(scopes);
    }

    private static DomainException invalid(String message) {
        return new DomainException(Kind.UNPROCESSABLE, "INVALID_API_KEY", message);
    }
}
