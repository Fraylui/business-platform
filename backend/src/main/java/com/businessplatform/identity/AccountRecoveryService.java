package com.businessplatform.identity;

import com.businessplatform.audit.AuditLog;
import com.businessplatform.common.ApiException;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** Recovers access through a confirmed email address or a temporary password from the business. */
@Service
public class AccountRecoveryService {

    private static final Logger log = LoggerFactory.getLogger(AccountRecoveryService.class);
    private static final String PASSWORD_RESET = "password_reset";
    private static final String EMAIL_VERIFICATION = "email_verification";
    private static final Duration RESET_LIFETIME = Duration.ofMinutes(30);
    private static final Duration VERIFICATION_LIFETIME = Duration.ofHours(24);
    private static final int MAXIMUM_LINKS_PER_HOUR = 3;

    private final JdbcTemplate database;
    private final TransactionTemplate transaction;
    private final PasswordRules passwords;
    private final MailSender mail;
    private final String publicUrl;
    private final AuditLog audit;

    AccountRecoveryService(
            JdbcTemplate database,
            TransactionTemplate transaction,
            PasswordRules passwords,
            MailSender mail,
            @Value("${platform.public-url}") String publicUrl,
            AuditLog audit) {
        this.database = database;
        this.transaction = transaction;
        this.passwords = passwords;
        this.mail = mail;
        this.publicUrl = publicUrl.replaceAll("/+$", "");
        this.audit = audit;
    }

    /** Works in the background so the response never reveals whether the account exists. */
    public void requestPasswordReset(String phone) {
        Thread.startVirtualThread(() -> {
            try {
                sendResetLink(phone);
            } catch (RuntimeException exception) {
                log.error("Could not send a password recovery message", exception);
            }
        });
    }

    public void confirmPasswordReset(String token, String newPassword) {
        var email = transaction.execute(status -> {
            var personId = consume(token, PASSWORD_RESET).orElseThrow(AccountRecoveryService::invalidLink);
            var phone = database.queryForObject("SELECT phone FROM person WHERE id = ?", String.class, personId);
            passwords.requireAcceptable(newPassword, phone);
            replacePassword(personId, passwords.hash(newPassword), false);
            audit.recordAccountEvent(database, personId, "auth.password_reset");
            return verifiedEmail(personId);
        });
        if (email != null) {
            deliver(new MailSender.Mail(
                    email,
                    "Tu contraseña fue cambiada",
                    "Tu contraseña se cambió y cerramos las sesiones abiertas.\n\nSi no fuiste tú, comunícate con soporte de inmediato."));
        }
    }

    /** A stolen session alone cannot redirect recovery messages to another inbox. */
    public void requestEmailChange(AuthenticatedPerson person, String currentPassword, String email) {
        var hash = database.queryForObject(
                "SELECT password_hash FROM person_credential WHERE person_id = ?", String.class, person.personId());
        if (!passwords.matches(currentPassword, hash)) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "La contraseña no es correcta.");
        }
        if (linksInTheLastHour(person.personId(), EMAIL_VERIFICATION) >= MAXIMUM_LINKS_PER_HOUR) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "TOO_MANY_EMAILS", "Ya enviamos varios enlaces. Inténtalo de nuevo en una hora.");
        }
        startEmailVerification(person.personId(), email);
    }

    public void startEmailVerification(UUID personId, String email) {
        var address = email.strip().toLowerCase(Locale.ROOT);
        var token = issue(personId, EMAIL_VERIFICATION, address, VERIFICATION_LIFETIME);
        Thread.startVirtualThread(() -> deliver(new MailSender.Mail(
                address,
                "Confirma tu correo",
                "Confirma este correo para poder recuperar tu contraseña:\n\n%s/verificar-correo?token=%s\n\nEl enlace vence en 24 horas. Si no fuiste tú, ignora este mensaje."
                        .formatted(publicUrl, token))));
    }

    public void confirmEmail(String token) {
        var previous = transaction.execute(status -> {
            var row = database.query(
                            "SELECT person_id, email FROM account_token WHERE token_hash = ? AND purpose = ? AND used_at IS NULL AND expires_at > now() FOR UPDATE",
                            (result, index) -> new PendingEmail(result.getObject("person_id", UUID.class), result.getString("email")),
                            SecureTokens.hash(token),
                            EMAIL_VERIFICATION)
                    .stream()
                    .findFirst()
                    .orElseThrow(AccountRecoveryService::invalidLink);
            var before = verifiedEmail(row.personId());
            database.update("UPDATE account_token SET used_at = now() WHERE person_id = ? AND used_at IS NULL", row.personId());
            database.update("UPDATE person SET verified_email = ?, email_verified_at = now() WHERE id = ?", row.email(), row.personId());
            return before != null && !before.equals(row.email()) ? Optional.of(before) : Optional.<String>empty();
        });
        previous.ifPresent(address -> deliver(new MailSender.Mail(
                address,
                "Tu correo de recuperación cambió",
                "El correo para recuperar tu cuenta fue reemplazado.\n\nSi no fuiste tú, comunícate con soporte de inmediato.")));
    }

    public Optional<String> confirmedEmail(UUID personId) {
        return Optional.ofNullable(verifiedEmail(personId));
    }

    /** The new password works once: the person must replace it, and every open session ends. */
    public String issueTemporaryPassword(UUID personId) {
        var temporary = passwords.temporaryPassword();
        var hash = passwords.hash(temporary);
        transaction.executeWithoutResult(status -> {
            replacePassword(personId, hash, true);
            audit.recordAccountEvent(database, personId, "auth.temporary_password_issued");
        });
        return temporary;
    }

    private void sendResetLink(String phone) {
        var candidates = database.query(
                "SELECT id, verified_email FROM person WHERE phone = ? AND status = 'active' AND verified_email IS NOT NULL",
                (row, index) -> new PendingEmail(row.getObject("id", UUID.class), row.getString("verified_email")),
                phone);
        if (candidates.isEmpty() || linksInTheLastHour(candidates.getFirst().personId(), PASSWORD_RESET) >= MAXIMUM_LINKS_PER_HOUR) {
            return;
        }
        var person = candidates.getFirst();
        var token = issue(person.personId(), PASSWORD_RESET, null, RESET_LIFETIME);
        mail.send(new MailSender.Mail(
                person.email(),
                "Recupera tu contraseña",
                "Usa este enlace para crear una nueva contraseña:\n\n%s/recuperar-clave?token=%s\n\nVence en 30 minutos y sirve una sola vez. Si no lo pediste, ignora este mensaje."
                        .formatted(publicUrl, token)));
    }

    private String issue(UUID personId, String purpose, String email, Duration lifetime) {
        var token = SecureTokens.generate();
        database.update(
                "INSERT INTO account_token (token_hash, person_id, purpose, email, expires_at) VALUES (?, ?, ?, ?, ?)",
                SecureTokens.hash(token),
                personId,
                purpose,
                email,
                Timestamp.from(Instant.now().plus(lifetime)));
        return token;
    }

    private Optional<UUID> consume(String token, String purpose) {
        var personId = database.query(
                        "SELECT person_id FROM account_token WHERE token_hash = ? AND purpose = ? AND used_at IS NULL AND expires_at > now() FOR UPDATE",
                        (row, index) -> row.getObject("person_id", UUID.class),
                        SecureTokens.hash(token),
                        purpose)
                .stream()
                .findFirst();
        personId.ifPresent(id -> database.update(
                "UPDATE account_token SET used_at = now() WHERE person_id = ? AND purpose = ? AND used_at IS NULL", id, purpose));
        return personId;
    }

    private void replacePassword(UUID personId, String hash, boolean mustChange) {
        database.update(
                """
                UPDATE person_credential
                SET password_hash = ?, must_change_password = ?, failed_attempts = 0, locked_until = NULL, updated_at = now()
                WHERE person_id = ?
                """,
                hash,
                mustChange,
                personId);
        database.update("UPDATE auth_session SET revoked_at = now() WHERE person_id = ? AND revoked_at IS NULL", personId);
        database.update(
                "UPDATE account_token SET used_at = now() WHERE person_id = ? AND purpose = ? AND used_at IS NULL", personId, PASSWORD_RESET);
    }

    private String verifiedEmail(UUID personId) {
        return database.queryForList("SELECT verified_email FROM person WHERE id = ?", String.class, personId).stream()
                .filter(Objects::nonNull)
                .findFirst()
                .orElse(null);
    }

    private int linksInTheLastHour(UUID personId, String purpose) {
        var count = database.queryForObject(
                "SELECT count(*) FROM account_token WHERE person_id = ? AND purpose = ? AND created_at > now() - interval '1 hour'",
                Integer.class,
                personId,
                purpose);
        return count == null ? 0 : count;
    }

    private void deliver(MailSender.Mail message) {
        try {
            mail.send(message);
        } catch (RuntimeException exception) {
            log.error("Could not send an account message", exception);
        }
    }

    private static ApiException invalidLink() {
        return new ApiException(HttpStatus.BAD_REQUEST, "INVALID_LINK", "Este enlace ya no sirve. Pide uno nuevo.");
    }

    private record PendingEmail(UUID personId, String email) {}
}
