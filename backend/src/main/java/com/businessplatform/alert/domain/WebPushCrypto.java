package com.businessplatform.alert.domain;

import java.math.BigInteger;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.SecureRandom;
import java.security.Signature;
import java.security.interfaces.ECPrivateKey;
import java.security.interfaces.ECPublicKey;
import java.security.spec.ECGenParameterSpec;
import java.security.spec.ECParameterSpec;
import java.security.spec.ECPoint;
import java.security.spec.ECPrivateKeySpec;
import java.security.spec.ECPublicKeySpec;
import java.util.Arrays;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.KeyAgreement;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Message encryption for web push (RFC 8291, aes128gcm) and the server's signed identity (VAPID, RFC 8292), with the
 * JDK alone. Keys travel as unpadded base64url: public keys as 65-byte uncompressed points, private keys as 32 bytes.
 */
public final class WebPushCrypto {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final int RECORD_SIZE = 4096;
    private static final Base64.Encoder ENCODER = Base64.getUrlEncoder().withoutPadding();
    private static final Base64.Decoder DECODER = Base64.getUrlDecoder();
    private static final ECParameterSpec CURVE = ((ECPublicKey) generate().getPublic()).getParams();

    private WebPushCrypto() {}

    public record Keys(String publicKey, String privateKey) {}

    public static Keys newKeys() {
        var pair = generate();
        return new Keys(ENCODER.encodeToString(encode((ECPublicKey) pair.getPublic())), ENCODER.encodeToString(unsigned(((ECPrivateKey) pair.getPrivate()).getS())));
    }

    /** The body to post to the push service for one subscriber. */
    public static byte[] encrypt(byte[] plaintext, String subscriberPublicKey, String subscriberAuth) {
        try {
            var uaPublic = DECODER.decode(subscriberPublicKey);
            var auth = DECODER.decode(subscriberAuth);
            var ephemeral = generate();
            var asPublic = encode((ECPublicKey) ephemeral.getPublic());
            var agreement = KeyAgreement.getInstance("ECDH");
            agreement.init(ephemeral.getPrivate());
            agreement.doPhase(publicKey(uaPublic), true);
            var shared = agreement.generateSecret();

            var keyInfo = concat("WebPush: info\0".getBytes(StandardCharsets.US_ASCII), uaPublic, asPublic);
            var ikm = hkdf(auth, shared, keyInfo, 32);
            var salt = new byte[16];
            RANDOM.nextBytes(salt);
            var contentKey = hkdf(salt, ikm, "Content-Encoding: aes128gcm\0".getBytes(StandardCharsets.US_ASCII), 16);
            var nonce = hkdf(salt, ikm, "Content-Encoding: nonce\0".getBytes(StandardCharsets.US_ASCII), 12);

            var cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(contentKey, "AES"), new GCMParameterSpec(128, nonce));
            var sealed = cipher.doFinal(concat(plaintext, new byte[] {2}));

            return ByteBuffer.allocate(16 + 4 + 1 + asPublic.length + sealed.length)
                    .put(salt)
                    .putInt(RECORD_SIZE)
                    .put((byte) asPublic.length)
                    .put(asPublic)
                    .put(sealed)
                    .array();
        } catch (GeneralSecurityException failure) {
            throw new IllegalStateException("The push message could not be encrypted", failure);
        }
    }

    /** The signed token that tells the push service who sends, valid for twelve hours. */
    public static String vapidToken(String audience, String subject, long nowSeconds, Keys keys) {
        try {
            var header = ENCODER.encodeToString("{\"typ\":\"JWT\",\"alg\":\"ES256\"}".getBytes(StandardCharsets.UTF_8));
            var claims = ENCODER.encodeToString("{\"aud\":\"%s\",\"exp\":%d,\"sub\":\"%s\"}".formatted(audience, nowSeconds + 12 * 3600, subject)
                    .getBytes(StandardCharsets.UTF_8));
            var signer = Signature.getInstance("SHA256withECDSAinP1363Format");
            signer.initSign(privateKey(DECODER.decode(keys.privateKey())));
            signer.update((header + "." + claims).getBytes(StandardCharsets.US_ASCII));
            return header + "." + claims + "." + ENCODER.encodeToString(signer.sign());
        } catch (GeneralSecurityException failure) {
            throw new IllegalStateException("The push identity could not be signed", failure);
        }
    }

    /** A subscriber key must be a point on the curve; anything else is refused before it is stored. */
    public static boolean validSubscriberKeys(String publicKey, String auth) {
        try {
            var point = DECODER.decode(publicKey);
            publicKey(point);
            return point.length == 65 && DECODER.decode(auth).length == 16;
        } catch (IllegalArgumentException | GeneralSecurityException invalid) {
            return false;
        }
    }

    static byte[] hkdf(byte[] salt, byte[] ikm, byte[] info, int length) throws GeneralSecurityException {
        var extract = Mac.getInstance("HmacSHA256");
        extract.init(new SecretKeySpec(salt, "HmacSHA256"));
        var prk = extract.doFinal(ikm);
        var expand = Mac.getInstance("HmacSHA256");
        expand.init(new SecretKeySpec(prk, "HmacSHA256"));
        return Arrays.copyOf(expand.doFinal(concat(info, new byte[] {1})), length);
    }

    static ECPublicKey publicKey(byte[] point) throws GeneralSecurityException {
        if (point.length != 65 || point[0] != 4) {
            throw new GeneralSecurityException("Not an uncompressed point");
        }
        var x = new BigInteger(1, Arrays.copyOfRange(point, 1, 33));
        var y = new BigInteger(1, Arrays.copyOfRange(point, 33, 65));
        return (ECPublicKey) KeyFactory.getInstance("EC").generatePublic(new ECPublicKeySpec(new ECPoint(x, y), CURVE));
    }

    static ECPrivateKey privateKey(byte[] secret) throws GeneralSecurityException {
        return (ECPrivateKey) KeyFactory.getInstance("EC").generatePrivate(new ECPrivateKeySpec(new BigInteger(1, secret), CURVE));
    }

    static byte[] encode(ECPublicKey key) {
        return concat(new byte[] {4}, unsigned(key.getW().getAffineX()), unsigned(key.getW().getAffineY()));
    }

    private static KeyPair generate() {
        try {
            var generator = KeyPairGenerator.getInstance("EC");
            generator.initialize(new ECGenParameterSpec("secp256r1"), RANDOM);
            return generator.generateKeyPair();
        } catch (GeneralSecurityException failure) {
            throw new IllegalStateException("The P-256 curve is not available", failure);
        }
    }

    /** A coordinate as exactly 32 bytes, without a sign byte and with leading zeros kept. */
    private static byte[] unsigned(BigInteger value) {
        var bytes = value.toByteArray();
        var out = new byte[32];
        var length = Math.min(bytes.length, 32);
        System.arraycopy(bytes, bytes.length - length, out, 32 - length, length);
        return out;
    }

    private static byte[] concat(byte[]... parts) {
        var total = Arrays.stream(parts).mapToInt(part -> part.length).sum();
        var buffer = ByteBuffer.allocate(total);
        for (var part : parts) {
            buffer.put(part);
        }
        return buffer.array();
    }
}
