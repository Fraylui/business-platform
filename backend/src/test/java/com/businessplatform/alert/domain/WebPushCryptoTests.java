package com.businessplatform.alert.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.Signature;
import java.util.Arrays;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.KeyAgreement;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;

class WebPushCryptoTests {

    private static final Base64.Decoder DECODER = Base64.getUrlDecoder();

    @Test
    void theSubscriberCanReadWhatWasSent() throws Exception {
        var subscriber = WebPushCrypto.newKeys();
        var auth = Base64.getUrlEncoder().withoutPadding().encodeToString(new byte[] {1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16});
        var message = "{\"title\":\"Bodega Rosa\",\"body\":\"Tienes 2 avisos nuevos\"}".getBytes(StandardCharsets.UTF_8);

        var body = WebPushCrypto.encrypt(message, subscriber.publicKey(), auth);

        var buffer = ByteBuffer.wrap(body);
        var salt = new byte[16];
        buffer.get(salt);
        assertThat(buffer.getInt()).isEqualTo(4096);
        var keyId = new byte[buffer.get()];
        buffer.get(keyId);
        var sealed = new byte[buffer.remaining()];
        buffer.get(sealed);

        var agreement = KeyAgreement.getInstance("ECDH");
        agreement.init(WebPushCrypto.privateKey(DECODER.decode(subscriber.privateKey())));
        agreement.doPhase(WebPushCrypto.publicKey(keyId), true);
        var shared = agreement.generateSecret();
        var uaPublic = DECODER.decode(subscriber.publicKey());
        var info = ByteBuffer.allocate(14 + 65 + 65).put("WebPush: info\0".getBytes(StandardCharsets.US_ASCII)).put(uaPublic).put(keyId).array();
        var ikm = WebPushCrypto.hkdf(DECODER.decode(auth), shared, info, 32);
        var key = WebPushCrypto.hkdf(salt, ikm, "Content-Encoding: aes128gcm\0".getBytes(StandardCharsets.US_ASCII), 16);
        var nonce = WebPushCrypto.hkdf(salt, ikm, "Content-Encoding: nonce\0".getBytes(StandardCharsets.US_ASCII), 12);
        var cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, nonce));
        var opened = cipher.doFinal(sealed);

        assertThat(opened[opened.length - 1]).isEqualTo((byte) 2);
        assertThat(Arrays.copyOf(opened, opened.length - 1)).isEqualTo(message);
    }

    @Test
    void theServerIdentityIsSignedWithItsKey() throws Exception {
        var server = WebPushCrypto.newKeys();
        var token = WebPushCrypto.vapidToken("https://fcm.googleapis.com", "https://app.example", 1_000, server);
        var parts = token.split("\\.");
        assertThat(parts).hasSize(3);
        assertThat(new String(DECODER.decode(parts[1]), StandardCharsets.UTF_8)).isEqualTo("{\"aud\":\"https://fcm.googleapis.com\",\"exp\":44200,\"sub\":\"https://app.example\"}");
        var verifier = Signature.getInstance("SHA256withECDSAinP1363Format");
        verifier.initVerify(WebPushCrypto.publicKey(DECODER.decode(server.publicKey())));
        verifier.update((parts[0] + "." + parts[1]).getBytes(StandardCharsets.US_ASCII));
        assertThat(verifier.verify(DECODER.decode(parts[2]))).isTrue();
    }

    @Test
    void onlyRealSubscriberKeysAreAccepted() {
        var subscriber = WebPushCrypto.newKeys();
        var auth = Base64.getUrlEncoder().withoutPadding().encodeToString(new byte[16]);
        assertThat(WebPushCrypto.validSubscriberKeys(subscriber.publicKey(), auth)).isTrue();
        assertThat(WebPushCrypto.validSubscriberKeys("bm90LWEta2V5", auth)).isFalse();
        assertThat(WebPushCrypto.validSubscriberKeys(subscriber.publicKey(), "c2hvcnQ")).isFalse();
    }
}
