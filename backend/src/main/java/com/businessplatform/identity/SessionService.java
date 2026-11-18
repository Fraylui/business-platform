package com.businessplatform.identity;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/** Server-side sessions: revocable at once and validated without any external service. */
@Service
public class SessionService {

    private static final Duration TOUCH_INTERVAL = Duration.ofMinutes(1);

    private final JdbcTemplate database;
    private final IdentityProperties properties;

    SessionService(JdbcTemplate database, IdentityProperties properties) {
        this.database = database;
        this.properties = properties;
    }

    /** Returns the raw token. It is shown only to the browser and never stored. */
    public String start(UUID personId) {
        var token = SecureTokens.generate();
        var now = Instant.now();
        var absolute = now.plus(properties.sessionAbsoluteTimeout());
        var idle = min(now.plus(properties.sessionIdleTimeout()), absolute);
        database.update(
                "INSERT INTO auth_session (token_hash, person_id, idle_expires_at, absolute_expires_at) VALUES (?, ?, ?, ?)",
                SecureTokens.hash(token),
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
                (row, index) -> new ActiveSession(
                        new AuthenticatedPerson(
                                row.getObject("person_id", UUID.class),
                                row.getObject("id", UUID.class),
                                row.getBoolean("must_change_password")),
                        row.getTimestamp("last_seen_at").toInstant(),
                        row.getTimestamp("absolute_expires_at").toInstant()),
                (Object) SecureTokens.hash(token));
        rows.forEach(session -> touchIfStale(session.person().sessionId(), session.lastSeen(), session.absoluteExpiry()));
        return rows.stream().map(ActiveSession::person).findFirst();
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

    private record ActiveSession(AuthenticatedPerson person, Instant lastSeen, Instant absoluteExpiry) {}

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
}
