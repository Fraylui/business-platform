package com.businessplatform.identity.adapter.out;

import com.businessplatform.identity.application.port.PasswordHasher;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.stereotype.Component;

/** OWASP's minimum Argon2id settings: 19 MiB of memory, 2 iterations and 1 thread. */
@Component
class Argon2PasswordHasher implements PasswordHasher {

    private final Argon2PasswordEncoder encoder = new Argon2PasswordEncoder(16, 32, 1, 19456, 2);
    private final String decoyHash = encoder.encode("decoy-used-to-keep-login-timing-constant");

    @Override
    public String hash(String password) {
        return encoder.encode(password);
    }

    @Override
    public boolean matches(String password, String storedHash) {
        return encoder.matches(password, storedHash == null ? decoyHash : storedHash) && storedHash != null;
    }
}
