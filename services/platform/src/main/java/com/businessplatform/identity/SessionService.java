package com.businessplatform.identity;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/** Server-side sessions: revocable at once and validated without any external service. */
@Service
public class SessionService {

    private static final int TOKEN_BYTES = 32;
    private static final Duration TOUCH_INTERVAL = Duration.ofMinutes(1);

    private final JdbcTemplate database;
    private final IdentityProperties properties;
    private final SecureRandom random = new SecureRandom();

    SessionService(JdbcTemplate database, IdentityProperties properties) {
        this.database = database;
        this.properties = properties;
    }

    /** Returns the raw token. It is shown only to the browser and never stored. */
    public String start(UUID personId) {
        var bytes = new byte[TOKEN_BYTES];
        random.nextBytes(bytes);
        var token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        var now = Instant.now();
        var absolute = now.plus(properties.sessionAbsoluteTimeout());
        var idle = min(now.plus(properties.sessionIdleTimeout()), absolute);
        database.update(
                "INSERT INTO auth_session (token_hash, person_id, idle_expires_at, absolute_expires_at) VALUES (?, ?, ?, ?)",
                hash(token),
                personId,
                Timestamp.from(idle),
                Timestamp.from(absolute));
        return token;
    }

    public Optional<AuthenticatedPerson> resolve(String token) {
        var rows = database.query(
                """
                SELECT s.id, s.person_id, s.last_seen_at, s.absolute_expires_at, c.must_change_password
                FROM auth_session s
                JOIN person p ON p.id = s.person_id AND p.status = 'active'
                JOIN person_credential c ON c.person_id = p.id
                WHERE s.token_hash = ?
                  AND s.revoked_at IS NULL
                  AND s.idle_expires_at > now()
                  AND s.absolute_expires_at > now()
                """,
                (row, index) -> {
                    var sessionId = row.getObject("id", UUID.class);
                    touchIfStale(sessionId, row.getTimestamp("last_seen_at").toInstant(), row.getTimestamp("absolute_expires_at").toInstant());
                    return new AuthenticatedPerson(
                            row.getObject("person_id", UUID.class), sessionId, row.getBoolean("must_change_password"));
                },
                (Object) hash(token));
        return rows.stream().findFirst();
    }

    public void revoke(UUID sessionId) {
        database.update("UPDATE auth_session SET revoked_at = now() WHERE id = ? AND revoked_at IS NULL", sessionId);
    }

    void revokeAllExcept(UUID personId, UUID keptSessionId) {
        database.update(
                "UPDATE auth_session SET revoked_at = now() WHERE person_id = ? AND id <> ? AND revoked_at IS NULL",
                personId,
                keptSessionId);
    }

    private void touchIfStale(UUID sessionId, Instant lastSeen, Instant absolute) {
        var now = Instant.now();
        if (Duration.between(lastSeen, now).compareTo(TOUCH_INTERVAL) < 0) {
            return;
        }
        database.update(
                "UPDATE auth_session SET last_seen_at = now(), idle_expires_at = ? WHERE id = ?",
                Timestamp.from(min(now.plus(properties.sessionIdleTimeout()), absolute)),
                sessionId);
    }

    private static Instant min(Instant first, Instant second) {
        return first.isBefore(second) ? first : second;
    }

    private static byte[] hash(String token) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is required", exception);
        }
    }
}
