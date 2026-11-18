package com.businessplatform.identity.adapter.out;

import com.businessplatform.identity.application.port.SecretProtector;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** AES-256-GCM with its own key, separate from the one that protects business databases. */
@Component
class AesGcmSecretProtector implements SecretProtector {

    private static final int NONCE_BYTES = 12;
    private static final int TAG_BITS = 128;
    private static final int KEY_BYTES = 32;

    private final SecretKeySpec key;
    private final SecureRandom random = new SecureRandom();

    AesGcmSecretProtector(@Value("${platform.identity.two-step-key}") String encodedKey) {
        var bytes = Base64.getDecoder().decode(encodedKey);
        if (bytes.length != KEY_BYTES) {
            throw new IllegalStateException("platform.identity.two-step-key must be 32 bytes encoded in Base64");
        }
        this.key = new SecretKeySpec(bytes, "AES");
    }

    @Override
    public byte[] protect(byte[] secret, String owner) {
        try {
            var nonce = new byte[NONCE_BYTES];
            random.nextBytes(nonce);
            var encrypted = cipher(Cipher.ENCRYPT_MODE, nonce, owner).doFinal(secret);
            return ByteBuffer.allocate(NONCE_BYTES + encrypted.length).put(nonce).put(encrypted).array();
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException("Could not encrypt the secret", exception);
        }
    }

    @Override
    public byte[] reveal(byte[] protectedSecret, String owner) {
        try {
            var nonce = Arrays.copyOfRange(protectedSecret, 0, NONCE_BYTES);
            return cipher(Cipher.DECRYPT_MODE, nonce, owner).doFinal(protectedSecret, NONCE_BYTES, protectedSecret.length - NONCE_BYTES);
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException("Could not decrypt the secret", exception);
        }
    }

    private Cipher cipher(int mode, byte[] nonce, String owner) throws GeneralSecurityException {
        var cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(mode, key, new GCMParameterSpec(TAG_BITS, nonce));
        cipher.updateAAD(owner.getBytes(StandardCharsets.UTF_8));
        return cipher;
    }
}
