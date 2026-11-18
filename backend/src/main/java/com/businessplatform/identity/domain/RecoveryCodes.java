package com.businessplatform.identity.domain;

import java.security.SecureRandom;
import java.util.List;
import java.util.Locale;
import java.util.stream.IntStream;

/** Single-use codes for the day the person loses the phone that holds the authenticator. */
public final class RecoveryCodes {

    private static final int COUNT = 10;
    private static final int CODE_BYTES = 16;
    private static final int GROUP_LENGTH = 4;
    private static final SecureRandom RANDOM = new SecureRandom();

    private RecoveryCodes() {}

    public static List<String> generate() {
        return IntStream.range(0, COUNT).mapToObj(index -> newCode()).toList();
    }

    /** People may type a code with or without hyphens, spaces or capital letters. */
    public static String normalize(String code) {
        return code.replaceAll("[^A-Za-z0-9]", "").toUpperCase(Locale.ROOT);
    }

    private static String newCode() {
        var bytes = new byte[CODE_BYTES];
        RANDOM.nextBytes(bytes);
        return Totp.base32(bytes).replaceAll("(.{" + GROUP_LENGTH + "})(?=.)", "$1-");
    }
}
