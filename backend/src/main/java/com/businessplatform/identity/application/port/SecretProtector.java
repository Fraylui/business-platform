package com.businessplatform.identity.application.port;

/** Encrypts a secret and binds it to its owner, so it cannot be moved to another account. */
public interface SecretProtector {

    byte[] protect(byte[] secret, String owner);

    byte[] reveal(byte[] protectedSecret, String owner);
}
