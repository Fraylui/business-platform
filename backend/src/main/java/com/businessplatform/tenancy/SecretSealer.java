package com.businessplatform.tenancy;

/**
 * Keeps a secret the platform must read back later, such as a webhook signing key, encrypted at rest. The context ties
 * the sealed bytes to one place: the same bytes moved elsewhere no longer open.
 */
public interface SecretSealer {

    byte[] seal(String secret, String context);

    String open(byte[] sealed, String context);
}
