package com.businessplatform.identity.application;

import com.businessplatform.common.DomainException;
import com.businessplatform.identity.AccountRecoveryService;
import com.businessplatform.identity.AuthenticatedPerson;
import com.businessplatform.identity.MailSender;
import com.businessplatform.identity.application.port.IdentityStore;
import com.businessplatform.identity.application.port.PasswordHasher;
import com.businessplatform.identity.domain.PasswordPolicy;
import com.businessplatform.identity.domain.SecureTokens;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class AccountRecoveryUseCases implements AccountRecoveryService {

    private static final Logger log = LoggerFactory.getLogger(AccountRecoveryUseCases.class);
    private static final String PASSWORD_RESET = "password_reset";
    private static final String EMAIL_VERIFICATION = "email_verification";
    private static final Duration RESET_LIFETIME = Duration.ofMinutes(30);
    private static final Duration VERIFICATION_LIFETIME = Duration.ofHours(24);
    private static final int MAXIMUM_LINKS_PER_HOUR = 3;

    private final IdentityStore store;
    private final TransactionTemplate transaction;
    private final PasswordHasher hasher;
    private final PasswordPolicy policy;
    private final MailSender mail;
    private final String publicUrl;

    public AccountRecoveryUseCases(
            IdentityStore store,
            TransactionTemplate transaction,
            PasswordHasher hasher,
            IdentityProperties properties,
            MailSender mail,
            @Value("${platform.public-url}") String publicUrl) {
        this.store = store;
        this.transaction = transaction;
        this.hasher = hasher;
        this.policy = new PasswordPolicy(properties.minimumPasswordLength());
        this.mail = mail;
        this.publicUrl = publicUrl.replaceAll("/+$", "");
    }

    @Override
    public void requestPasswordReset(String phone) {
        Thread.startVirtualThread(() -> {
            try {
                sendResetLink(phone);
            } catch (RuntimeException exception) {
                log.error("Could not send a password recovery message", exception);
            }
        });
    }

    @Override
    public void confirmPasswordReset(String token, String newPassword) {
        var email = transaction.execute(status -> {
            var personId = store.lockUsableToken(SecureTokens.hash(token), PASSWORD_RESET)
                    .orElseThrow(AccountRecoveryUseCases::invalidLink)
                    .personId();
            var profile = store.findProfile(personId).orElseThrow(AccountRecoveryUseCases::invalidLink);
            policy.requireAcceptable(newPassword, profile.phone());
            replacePassword(personId, hasher.hash(newPassword), false);
            store.recordAccountEvent(personId, "auth.password_reset");
            return store.findVerifiedEmail(personId);
        });
        if (email != null) {
            email.ifPresent(address -> deliver(new MailSender.Mail(
                    address,
                    "Tu contraseña fue cambiada",
                    "Tu contraseña se cambió y cerramos las sesiones abiertas.\n\nSi no fuiste tú, comunícate con soporte de inmediato.")));
        }
    }

    @Override
    public void requestEmailChange(AuthenticatedPerson person, String currentPassword, String email) {
        var hash = store.findPasswordHash(person.personId()).orElse(null);
        if (!hasher.matches(currentPassword, hash)) {
            throw new DomainException(DomainException.Kind.UNAUTHORIZED, "INVALID_CREDENTIALS", "La contraseña no es correcta.");
        }
        if (store.countTokensInTheLastHour(person.personId(), EMAIL_VERIFICATION) >= MAXIMUM_LINKS_PER_HOUR) {
            throw new DomainException(
                    DomainException.Kind.TOO_MANY_REQUESTS, "TOO_MANY_EMAILS", "Ya enviamos varios enlaces. Inténtalo de nuevo en una hora.");
        }
        startEmailVerification(person.personId(), email);
    }

    @Override
    public void startEmailVerification(UUID personId, String email) {
        var address = email.strip().toLowerCase(Locale.ROOT);
        var token = issue(personId, EMAIL_VERIFICATION, address, VERIFICATION_LIFETIME);
        Thread.startVirtualThread(() -> deliver(new MailSender.Mail(
                address,
                "Confirma tu correo",
                "Confirma este correo para poder recuperar tu contraseña:\n\n%s/verificar-correo?token=%s\n\nEl enlace vence en 24 horas. Si no fuiste tú, ignora este mensaje."
                        .formatted(publicUrl, token))));
    }

    @Override
    public void confirmEmail(String token) {
        var previous = transaction.execute(status -> {
            var pending = store.lockUsableToken(SecureTokens.hash(token), EMAIL_VERIFICATION)
                    .orElseThrow(AccountRecoveryUseCases::invalidLink);
            var before = store.findVerifiedEmail(pending.personId());
            store.markAllTokensUsed(pending.personId());
            store.saveVerifiedEmail(pending.personId(), pending.email());
            return before.filter(address -> !address.equals(pending.email()));
        });
        if (previous != null) {
            previous.ifPresent(address -> deliver(new MailSender.Mail(
                    address,
                    "Tu correo de recuperación cambió",
                    "El correo para recuperar tu cuenta fue reemplazado.\n\nSi no fuiste tú, comunícate con soporte de inmediato.")));
        }
    }

    @Override
    public Optional<String> confirmedEmail(UUID personId) {
        return store.findVerifiedEmail(personId);
    }

    @Override
    public String issueTemporaryPassword(UUID personId) {
        var temporary = PasswordPolicy.temporaryPassword();
        var hash = hasher.hash(temporary);
        transaction.executeWithoutResult(status -> {
            replacePassword(personId, hash, true);
            store.recordAccountEvent(personId, "auth.temporary_password_issued");
        });
        return temporary;
    }

    private void sendResetLink(String phone) {
        var target = store.findRecoveryTarget(phone);
        if (target.isEmpty() || store.countTokensInTheLastHour(target.get().personId(), PASSWORD_RESET) >= MAXIMUM_LINKS_PER_HOUR) {
            return;
        }
        var token = issue(target.get().personId(), PASSWORD_RESET, null, RESET_LIFETIME);
        mail.send(new MailSender.Mail(
                target.get().email(),
                "Recupera tu contraseña",
                "Usa este enlace para crear una nueva contraseña:\n\n%s/recuperar-clave?token=%s\n\nVence en 30 minutos y sirve una sola vez. Si no lo pediste, ignora este mensaje."
                        .formatted(publicUrl, token)));
    }

    private String issue(UUID personId, String purpose, String email, Duration lifetime) {
        var token = SecureTokens.generate();
        store.insertToken(SecureTokens.hash(token), personId, purpose, email, Instant.now().plus(lifetime));
        return token;
    }

    private void replacePassword(UUID personId, String hash, boolean mustChange) {
        store.replacePassword(personId, hash, mustChange);
        store.revokeAllSessions(personId);
        store.markTokensUsed(personId, PASSWORD_RESET);
    }

    private void deliver(MailSender.Mail message) {
        try {
            mail.send(message);
        } catch (RuntimeException exception) {
            log.error("Could not send an account message", exception);
        }
    }

    private static DomainException invalidLink() {
        return new DomainException(DomainException.Kind.INVALID, "INVALID_LINK", "Este enlace ya no sirve. Pide uno nuevo.");
    }
}
