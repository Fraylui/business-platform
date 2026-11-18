package com.businessplatform.identity;

import com.businessplatform.audit.AuditLog;
import com.businessplatform.common.ApiException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class IdentityService {

    private static final RowMapper<PersonProfile> PROFILE = (row, index) -> new PersonProfile(
            row.getObject("id", UUID.class),
            row.getString("first_names"),
            row.getString("paternal_surname"),
            row.getString("maternal_surname"),
            row.getString("phone"));

    private final JdbcTemplate database;
    private final PasswordRules passwords;
    private final SessionService sessions;
    private final IdentityProperties properties;
    private final AuditLog audit;

    IdentityService(
            JdbcTemplate database,
            PasswordRules passwords,
            SessionService sessions,
            IdentityProperties properties,
            AuditLog audit) {
        this.database = database;
        this.passwords = passwords;
        this.sessions = sessions;
        this.properties = properties;
        this.audit = audit;
    }

    public record NewPerson(String firstNames, String paternalSurname, String maternalSurname, String phone) {}

    public record InvitedPerson(PersonProfile profile, Optional<String> temporaryPassword) {}

    @Transactional
    public UUID register(NewPerson person, String password) {
        passwords.requireAcceptable(password, person.phone());
        var personId = insertPerson(person);
        insertCredential(personId, passwords.hash(password), false);
        return personId;
    }

    /** Reuses the identity when the phone already exists, so one person never needs two accounts. */
    @Transactional
    public InvitedPerson invite(NewPerson person) {
        var existing = findByPhone(person.phone());
        if (existing.isPresent()) {
            return new InvitedPerson(existing.get(), Optional.empty());
        }
        var personId = insertPerson(person);
        var temporary = passwords.temporaryPassword();
        insertCredential(personId, passwords.hash(temporary), true);
        var profile = new PersonProfile(personId, person.firstNames(), person.paternalSurname(), person.maternalSurname(), person.phone());
        return new InvitedPerson(profile, Optional.of(temporary));
    }

    /** Removes an identity whose registration could not be completed. */
    public void discardRegistration(UUID personId) {
        database.update("DELETE FROM person WHERE id = ?", personId);
    }

    public PersonProfile profile(UUID personId) {
        return database.query("SELECT * FROM person WHERE id = ?", PROFILE, personId).stream()
                .findFirst()
                .orElseThrow(ApiException::notFound);
    }

    /** The same answer for an unknown phone, a wrong password, or a locked account. */
    public UUID authenticate(String phone, String password) {
        record Candidate(UUID id, String hash, int failures, Timestamp lockedUntil) {}
        var candidate = database.query(
                        """
                        SELECT p.id, c.password_hash, c.failed_attempts, c.locked_until
                        FROM person p JOIN person_credential c ON c.person_id = p.id
                        WHERE p.phone = ? AND p.status = 'active'
                        """,
                        (row, index) -> new Candidate(
                                row.getObject("id", UUID.class),
                                row.getString("password_hash"),
                                row.getInt("failed_attempts"),
                                row.getTimestamp("locked_until")),
                        phone)
                .stream()
                .findFirst();

        var passwordMatches = passwords.matches(password, candidate.map(Candidate::hash).orElse(null));
        if (candidate.isEmpty()) {
            throw invalidCredentials();
        }
        var person = candidate.get();
        var locked = person.lockedUntil() != null && person.lockedUntil().toInstant().isAfter(Instant.now());
        if (locked) {
            audit.recordAccountEvent(database, person.id(), "auth.login_blocked");
            throw invalidCredentials();
        }
        if (!passwordMatches) {
            recordFailure(person.id(), person.failures());
            audit.recordAccountEvent(database, person.id(), "auth.login_failed");
            throw invalidCredentials();
        }
        database.update("UPDATE person_credential SET failed_attempts = 0, locked_until = NULL WHERE person_id = ?", person.id());
        audit.recordAccountEvent(database, person.id(), "auth.login_succeeded");
        return person.id();
    }

    @Transactional
    public void changePassword(AuthenticatedPerson person, String currentPassword, String newPassword) {
        var profile = profile(person.personId());
        var hashes = database.queryForList(
                "SELECT password_hash FROM person_credential WHERE person_id = ?", String.class, person.personId());
        if (hashes.isEmpty() || !passwords.matches(currentPassword, hashes.getFirst())) {
            throw invalidCredentials();
        }
        passwords.requireAcceptable(newPassword, profile.phone());
        database.update(
                "UPDATE person_credential SET password_hash = ?, must_change_password = false, updated_at = now() WHERE person_id = ?",
                passwords.hash(newPassword),
                person.personId());
        sessions.revokeAllExcept(person.personId(), person.sessionId());
        audit.recordAccountEvent(database, person.personId(), "auth.password_changed");
    }

    private Optional<PersonProfile> findByPhone(String phone) {
        return database.query("SELECT * FROM person WHERE phone = ?", PROFILE, phone).stream().findFirst();
    }

    private UUID insertPerson(NewPerson person) {
        try {
            return database.queryForObject(
                    """
                    INSERT INTO person (first_names, paternal_surname, maternal_surname, phone)
                    VALUES (?, ?, ?, ?) RETURNING id
                    """,
                    UUID.class,
                    person.firstNames().strip(),
                    person.paternalSurname().strip(),
                    person.maternalSurname().strip(),
                    person.phone());
        } catch (DuplicateKeyException exception) {
            throw new ApiException(HttpStatus.CONFLICT, "PHONE_ALREADY_REGISTERED", "Ese celular ya tiene una cuenta. Inicia sesión.");
        }
    }

    private void insertCredential(UUID personId, String hash, boolean mustChange) {
        database.update(
                "INSERT INTO person_credential (person_id, password_hash, must_change_password) VALUES (?, ?, ?)",
                personId,
                hash,
                mustChange);
    }

    private void recordFailure(UUID personId, int previousFailures) {
        var failures = previousFailures + 1;
        if (failures >= properties.maximumFailedAttempts()) {
            database.update(
                    "UPDATE person_credential SET failed_attempts = 0, locked_until = ? WHERE person_id = ?",
                    Timestamp.from(Instant.now().plus(properties.lockDuration())),
                    personId);
        } else {
            database.update("UPDATE person_credential SET failed_attempts = ? WHERE person_id = ?", failures, personId);
        }
    }

    private static ApiException invalidCredentials() {
        return new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "Celular o contraseña incorrectos.");
    }
}
