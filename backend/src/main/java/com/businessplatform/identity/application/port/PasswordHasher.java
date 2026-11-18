package com.businessplatform.identity.application.port;

public interface PasswordHasher {

    String hash(String password);

    /** Always performs a full check, so a missing hash takes as long as a real one. */
    boolean matches(String password, String storedHash);
}
