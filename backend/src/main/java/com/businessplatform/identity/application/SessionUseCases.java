package com.businessplatform.identity.application;

import com.businessplatform.identity.AuthenticatedPerson;
import com.businessplatform.identity.SessionService;
import com.businessplatform.identity.application.port.IdentityStore;
import com.businessplatform.identity.domain.SecureTokens;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;

@Service
public class SessionUseCases implements SessionService {

    private static final Duration TOUCH_INTERVAL = Duration.ofMinutes(1);

    private final IdentityStore store;
    private final IdentityProperties properties;

    public SessionUseCases(IdentityStore store, IdentityProperties properties) {
        this.store = store;
        this.properties = properties;
    }

    @Override
    public String start(UUID personId) {
        var token = SecureTokens.generate();
        var now = Instant.now();
        var absolute = now.plus(properties.sessionAbsoluteTimeout());
        store.insertSession(SecureTokens.hash(token), personId, earliest(now.plus(properties.sessionIdleTimeout()), absolute), absolute);
        return token;
    }

    @Override
    public Optional<AuthenticatedPerson> resolve(String token) {
        return store.findActiveSession(SecureTokens.hash(token)).map(session -> {
            var now = Instant.now();
            if (Duration.between(session.lastSeen(), now).compareTo(TOUCH_INTERVAL) >= 0) {
                store.touchSession(session.sessionId(), earliest(now.plus(properties.sessionIdleTimeout()), session.absoluteExpiry()));
            }
            return new AuthenticatedPerson(session.personId(), session.sessionId(), session.mustChangePassword());
        });
    }

    @Override
    public void revoke(UUID sessionId) {
        store.revokeSession(sessionId);
    }

    private static Instant earliest(Instant first, Instant second) {
        return first.isBefore(second) ? first : second;
    }
}
