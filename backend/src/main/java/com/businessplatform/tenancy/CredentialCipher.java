package com.businessplatform.tenancy;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.stereotype.Component;

/** Encrypts database passwords with AES-256-GCM; any tampering makes decryption fail. */
@Component
class CredentialCipher implements SecretSealer {

    private static final int NONCE_BYTES = 12;
    private static final int TAG_BITS = 128;
    private static final int KEY_BYTES = 32;

    private final SecretKeySpec key;
    private final SecureRandom random = new SecureRandom();

    CredentialCipher(TenancyProperties properties) {
        var bytes = Base64.getDecoder().decode(properties.credentialKey());
        if (bytes.length != KEY_BYTES) {
            throw new IllegalStateException("platform.tenancy.credential-key must be 32 bytes encoded in Base64");
        }
        this.key = new SecretKeySpec(bytes, "AES");
    }

    byte[] encrypt(String secret, String context) {
        try {
            var nonce = new byte[NONCE_BYTES];
            random.nextBytes(nonce);
            var cipher = cipher(Cipher.ENCRYPT_MODE, nonce, context);
            var encrypted = cipher.doFinal(secret.getBytes(StandardCharsets.UTF_8));
            return ByteBuffer.allocate(NONCE_BYTES + encrypted.length).put(nonce).put(encrypted).array();
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException("Could not encrypt the credential", exception);
        }
    }

    String decrypt(byte[] stored, String context) {
        try {
            var buffer = ByteBuffer.wrap(stored);
            var nonce = new byte[NONCE_BYTES];
            buffer.get(nonce);
            var encrypted = new byte[buffer.remaining()];
            buffer.get(encrypted);
            return new String(cipher(Cipher.DECRYPT_MODE, nonce, context).doFinal(encrypted), StandardCharsets.UTF_8);
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException("Could not decrypt the credential", exception);
        }
    }

    @Override
    public byte[] seal(String secret, String context) {
        return encrypt(secret, "sealed:" + context);
    }

    @Override
    public String open(byte[] sealed, String context) {
        return decrypt(sealed, "sealed:" + context);
    }

    /** The context binds the ciphertext to one business, so it cannot be moved to another row. */
    private Cipher cipher(int mode, byte[] nonce, String context) throws GeneralSecurityException {
        var cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(mode, key, new GCMParameterSpec(TAG_BITS, nonce));
        cipher.updateAAD(context.getBytes(StandardCharsets.UTF_8));
        return cipher;
    }
}
