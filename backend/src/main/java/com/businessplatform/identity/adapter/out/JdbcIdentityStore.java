package com.businessplatform.identity.adapter.out;

import com.businessplatform.audit.AuditLog;
import com.businessplatform.common.DomainException;
import com.businessplatform.identity.IdentityService.NewPerson;
import com.businessplatform.identity.PersonProfile;
import com.businessplatform.identity.application.port.IdentityStore;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

@Repository
class JdbcIdentityStore implements IdentityStore {

    private static final RowMapper<PersonProfile> PROFILE = (row, index) -> new PersonProfile(
            row.getObject("id", UUID.class),
            row.getString("first_names"),
            row.getString("paternal_surname"),
            row.getString("maternal_surname"),
            row.getString("phone"));

    private final JdbcTemplate database;
    private final AuditLog audit;

    JdbcIdentityStore(JdbcTemplate database, AuditLog audit) {
        this.database = database;
        this.audit = audit;
    }

    @Override
    public UUID insertPerson(NewPerson person) {
        try {
            return database.queryForObject(
                    "INSERT INTO person (first_names, paternal_surname, maternal_surname, phone) VALUES (?, ?, ?, ?) RETURNING id",
                    UUID.class,
                    person.firstNames().strip(),
                    person.paternalSurname().strip(),
                    person.maternalSurname().strip(),
                    person.phone());
        } catch (DuplicateKeyException exception) {
            throw new DomainException(DomainException.Kind.CONFLICT, "PHONE_ALREADY_REGISTERED", "Ese celular ya tiene una cuenta. Inicia sesión.");
        }
    }

    @Override
    public void insertCredential(UUID personId, String passwordHash, boolean mustChangePassword) {
        database.update(
                "INSERT INTO person_credential (person_id, password_hash, must_change_password) VALUES (?, ?, ?)",
                personId,
                passwordHash,
                mustChangePassword);
    }

    @Override
    public void deletePerson(UUID personId) {
        database.update("DELETE FROM person WHERE id = ?", personId);
    }

    @Override
    public Optional<PersonProfile> findProfile(UUID personId) {
        return database.query("SELECT * FROM person WHERE id = ?", PROFILE, personId).stream().findFirst();
    }

    @Override
    public Optional<PersonProfile> findProfileByPhone(String phone) {
        return database.query("SELECT * FROM person WHERE phone = ?", PROFILE, phone).stream().findFirst();
    }

    @Override
    public Optional<LoginCandidate> findLoginCandidate(String phone) {
        return database.query(
                        """
                        SELECT p.id, c.password_hash, c.failed_attempts, c.locked_until
                        FROM person p JOIN person_credential c ON c.person_id = p.id
                        WHERE p.phone = ? AND p.status = 'active'
                        """,
                        (row, index) -> new LoginCandidate(
                                row.getObject("id", UUID.class),
                                row.getString("password_hash"),
                                row.getInt("failed_attempts"),
                                instant(row.getTimestamp("locked_until"))),
                        phone)
                .stream()
                .findFirst();
    }

    @Override
    public Optional<String> findPasswordHash(UUID personId) {
        return database.queryForList("SELECT password_hash FROM person_credential WHERE person_id = ?", String.class, personId).stream()
                .findFirst();
    }

    @Override
    public void clearLoginFailures(UUID personId) {
        database.update("UPDATE person_credential SET failed_attempts = 0, locked_until = NULL WHERE person_id = ?", personId);
    }

    @Override
    public void setLoginFailures(UUID personId, int failures) {
        database.update("UPDATE person_credential SET failed_attempts = ? WHERE person_id = ?", failures, personId);
    }

    @Override
    public void lockLogin(UUID personId, Instant until) {
        database.update("UPDATE person_credential SET failed_attempts = 0, locked_until = ? WHERE person_id = ?", Timestamp.from(until), personId);
    }

    @Override
    public void updatePassword(UUID personId, String passwordHash) {
        database.update(
                "UPDATE person_credential SET password_hash = ?, must_change_password = false, updated_at = now() WHERE person_id = ?",
                passwordHash,
                personId);
    }

    @Override
    public void replacePassword(UUID personId, String passwordHash, boolean mustChangePassword) {
        database.update(
                """
                UPDATE person_credential
                SET password_hash = ?, must_change_password = ?, failed_attempts = 0, locked_until = NULL, updated_at = now()
                WHERE person_id = ?
                """,
                passwordHash,
                mustChangePassword,
                personId);
    }

    @Override
    public void recordAccountEvent(UUID personId, String action) {
        audit.recordAccountEvent(database, personId, action);
    }

    @Override
    public void insertSession(byte[] tokenHash, UUID personId, Instant idleExpiry, Instant absoluteExpiry) {
        database.update(
                "INSERT INTO auth_session (token_hash, person_id, idle_expires_at, absolute_expires_at) VALUES (?, ?, ?, ?)",
                tokenHash,
                personId,
                Timestamp.from(idleExpiry),
                Timestamp.from(absoluteExpiry));
    }

    @Override
    public Optional<ActiveSession> findActiveSession(byte[] tokenHash) {
        return database.query(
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
                                row.getObject("id", UUID.class),
                                row.getObject("person_id", UUID.class),
                                row.getBoolean("must_change_password"),
                                instant(row.getTimestamp("last_seen_at")),
                                instant(row.getTimestamp("absolute_expires_at"))),
                        (Object) tokenHash)
                .stream()
                .findFirst();
    }

    @Override
    public void touchSession(UUID sessionId, Instant idleExpiry) {
        database.update("UPDATE auth_session SET last_seen_at = now(), idle_expires_at = ? WHERE id = ?", Timestamp.from(idleExpiry), sessionId);
    }

    @Override
    public void revokeSession(UUID sessionId) {
        database.update("UPDATE auth_session SET revoked_at = now() WHERE id = ? AND revoked_at IS NULL", sessionId);
    }

    @Override
    public void revokeOtherSessions(UUID personId, UUID keptSessionId) {
        database.update(
                "UPDATE auth_session SET revoked_at = now() WHERE person_id = ? AND id <> ? AND revoked_at IS NULL", personId, keptSessionId);
    }

    @Override
    public void revokeAllSessions(UUID personId) {
        database.update("UPDATE auth_session SET revoked_at = now() WHERE person_id = ? AND revoked_at IS NULL", personId);
    }

    @Override
    public void insertToken(byte[] tokenHash, UUID personId, String purpose, String email, Instant expiresAt) {
        database.update(
                "INSERT INTO account_token (token_hash, person_id, purpose, email, expires_at) VALUES (?, ?, ?, ?, ?)",
                tokenHash,
                personId,
                purpose,
                email,
                Timestamp.from(expiresAt));
    }

    @Override
    public Optional<AccountToken> lockUsableToken(byte[] tokenHash, String purpose) {
        return database.query(
                        "SELECT person_id, email FROM account_token WHERE token_hash = ? AND purpose = ? AND used_at IS NULL AND expires_at > now() FOR UPDATE",
                        (row, index) -> new AccountToken(row.getObject("person_id", UUID.class), row.getString("email")),
                        tokenHash,
                        purpose)
                .stream()
                .findFirst();
    }

    @Override
    public void markTokensUsed(UUID personId, String purpose) {
        database.update("UPDATE account_token SET used_at = now() WHERE person_id = ? AND purpose = ? AND used_at IS NULL", personId, purpose);
    }

    @Override
    public void markAllTokensUsed(UUID personId) {
        database.update("UPDATE account_token SET used_at = now() WHERE person_id = ? AND used_at IS NULL", personId);
    }

    @Override
    public int countTokensInTheLastHour(UUID personId, String purpose) {
        var count = database.queryForObject(
                "SELECT count(*) FROM account_token WHERE person_id = ? AND purpose = ? AND created_at > now() - interval '1 hour'",
                Integer.class,
                personId,
                purpose);
        return count == null ? 0 : count;
    }

    @Override
    public Optional<RecoveryTarget> findRecoveryTarget(String phone) {
        return database.query(
                        "SELECT id, verified_email FROM person WHERE phone = ? AND status = 'active' AND verified_email IS NOT NULL",
                        (row, index) -> new RecoveryTarget(row.getObject("id", UUID.class), row.getString("verified_email")),
                        phone)
                .stream()
                .findFirst();
    }

    @Override
    public Optional<String> findVerifiedEmail(UUID personId) {
        return database.queryForList("SELECT verified_email FROM person WHERE id = ?", String.class, personId).stream()
                .filter(Objects::nonNull)
                .findFirst();
    }

    @Override
    public void saveVerifiedEmail(UUID personId, String email) {
        database.update("UPDATE person SET verified_email = ?, email_verified_at = now() WHERE id = ?", email, personId);
    }

    private static Instant instant(Timestamp timestamp) {
        return timestamp == null ? null : timestamp.toInstant();
    }
}
