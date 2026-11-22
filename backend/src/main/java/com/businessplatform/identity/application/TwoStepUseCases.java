package com.businessplatform.identity.application;

import com.businessplatform.common.DomainException;
import com.businessplatform.common.DomainException.Kind;
import com.businessplatform.identity.AuthenticatedPerson;
import com.businessplatform.identity.MailSender;
import com.businessplatform.identity.TwoStepService;
import com.businessplatform.identity.application.port.IdentityStore;
import com.businessplatform.identity.application.port.PasswordHasher;
import com.businessplatform.identity.application.port.SecretProtector;
import com.businessplatform.identity.application.port.TwoStepStore;
import com.businessplatform.identity.application.port.TwoStepStore.TwoStepRecord;
import com.businessplatform.identity.domain.RecoveryCodes;
import com.businessplatform.identity.domain.SecureTokens;
import com.businessplatform.identity.domain.Totp;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class TwoStepUseCases implements TwoStepService {

    private static final Logger log = LoggerFactory.getLogger(TwoStepUseCases.class);
    private static final Duration CHALLENGE_LIFETIME = Duration.ofMinutes(5);
    private static final Pattern APP_CODE = Pattern.compile("^[0-9]{6}$");

    private enum Outcome {
        ACCEPTED,
        REJECTED,
        LOCKED
    }

    private final TwoStepStore store;
    private final IdentityStore identity;
    private final SecretProtector protector;
    private final PasswordHasher hasher;
    private final IdentityProperties properties;
    private final TransactionTemplate transaction;
    private final MailSender mail;
    private final Clock clock;
    private final String issuer;

    public TwoStepUseCases(
            TwoStepStore store,
            IdentityStore identity,
            SecretProtector protector,
            PasswordHasher hasher,
            IdentityProperties properties,
            TransactionTemplate transaction,
            MailSender mail,
            Clock clock,
            @Value("${platform.identity.two-step-issuer}") String issuer) {
        this.store = store;
        this.identity = identity;
        this.protector = protector;
        this.hasher = hasher;
        this.properties = properties;
        this.transaction = transaction;
        this.mail = mail;
        this.clock = clock;
        this.issuer = issuer;
    }

    @Override
    public boolean isActive(UUID personId) {
        return store.isActive(personId);
    }

    @Override
    public Optional<String> startChallenge(UUID personId) {
        if (!store.isActive(personId)) {
            return Optional.empty();
        }
        var token = SecureTokens.generate();
        store.saveChallenge(personId, SecureTokens.hash(token), clock.instant().plus(CHALLENGE_LIFETIME));
        return Optional.of(token);
    }

    @Override
    public UUID completeChallenge(String challengeToken, String code) {
        var personId = store.findChallenge(SecureTokens.hash(challengeToken), clock.instant())
                .orElseThrow(() -> new DomainException(Kind.UNAUTHORIZED, "TWO_STEP_EXPIRED", "Tu ingreso venció. Escribe tu contraseña otra vez."));
        var outcome = transaction.execute(status -> {
            var result = verify(personId, code);
            if (result == Outcome.ACCEPTED) {
                store.removeChallenge(personId);
            }
            return result;
        });
        requireAccepted(outcome);
        return personId;
    }

    @Override
    public Enrollment beginSetup(AuthenticatedPerson person, String currentPassword) {
        requirePassword(person.personId(), currentPassword);
        if (store.isActive(person.personId())) {
            throw new DomainException(Kind.CONFLICT, "TWO_STEP_ALREADY_ACTIVE", "La verificación en dos pasos ya está activa.");
        }
        var secret = Totp.newSecret();
        store.savePending(person.personId(), protector.protect(secret, person.personId().toString()));
        var encoded = Totp.base32(secret);
        var phone = identity.findProfile(person.personId()).orElseThrow(DomainException::notFound).phone();
        var label = encode(issuer + ":" + phone);
        var uri = "otpauth://totp/%s?secret=%s&issuer=%s&algorithm=SHA1&digits=6&period=30".formatted(label, encoded, encode(issuer));
        return new Enrollment(encoded, uri);
    }

    @Override
    public List<String> confirmSetup(AuthenticatedPerson person, String code) {
        var personId = person.personId();
        var recoveryCodes = RecoveryCodes.generate();
        transaction.executeWithoutResult(status -> {
            var pending = store.lock(personId)
                    .filter(record -> !record.confirmed())
                    .orElseThrow(() -> new DomainException(Kind.CONFLICT, "TWO_STEP_NOT_STARTED", "Empieza la activación otra vez."));
            var step = Totp.match(secretOf(personId, pending), code, clock.instant(), null).orElseThrow(TwoStepUseCases::invalidCode);
            store.confirm(personId, step, clock.instant());
            store.replaceRecoveryCodes(personId, recoveryCodes.stream().map(TwoStepUseCases::hashOf).toList());
            identity.revokeOtherSessions(personId, person.sessionId());
            identity.recordAccountEvent(personId, "auth.two_step_enabled");
        });
        notifyChange(personId, "Activaste la verificación en dos pasos");
        return recoveryCodes;
    }

    @Override
    public void disable(AuthenticatedPerson person, String currentPassword, String code) {
        var personId = person.personId();
        requirePassword(personId, currentPassword);
        var outcome = transaction.execute(status -> {
            var result = verify(personId, code);
            if (result == Outcome.ACCEPTED) {
                store.remove(personId);
                identity.revokeOtherSessions(personId, person.sessionId());
                identity.recordAccountEvent(personId, "auth.two_step_disabled");
            }
            return result;
        });
        requireAccepted(outcome);
        notifyChange(personId, "Desactivaste la verificación en dos pasos");
    }

    @Override
    public void confirmCode(UUID personId, String code) {
        if (!isActive(personId)) {
            return;
        }
        if (code == null || code.isBlank()) {
            throw new DomainException(Kind.UNAUTHORIZED, "TWO_STEP_REQUIRED", "Escribe el código de tu aplicación de verificación.");
        }
        requireAccepted(transaction.execute(status -> verify(personId, code)));
    }

    /** Runs inside a transaction that also saves failed attempts, so they are never lost. */
    private Outcome verify(UUID personId, String code) {
        var record = store.lock(personId).filter(TwoStepRecord::confirmed).orElseThrow(TwoStepUseCases::invalidCode);
        var now = clock.instant();
        if (record.lockedUntil() != null && record.lockedUntil().isAfter(now)) {
            return Outcome.LOCKED;
        }
        var typed = code.strip();
        if (APP_CODE.matcher(typed).matches()) {
            var step = Totp.match(secretOf(personId, record), typed, now, record.lastUsedStep());
            if (step.isPresent()) {
                store.markAccepted(personId, step.getAsLong());
                return Outcome.ACCEPTED;
            }
        } else if (store.useRecoveryCode(personId, hashOf(typed), now)) {
            store.markAccepted(personId, record.lastUsedStep());
            identity.recordAccountEvent(personId, "auth.two_step_recovery_used");
            return Outcome.ACCEPTED;
        }
        var failures = record.failedAttempts() + 1;
        identity.recordAccountEvent(personId, "auth.two_step_failed");
        if (failures >= properties.maximumFailedAttempts()) {
            store.recordFailure(personId, 0, now.plus(properties.lockDuration()));
            return Outcome.LOCKED;
        }
        store.recordFailure(personId, failures, null);
        return Outcome.REJECTED;
    }

    private byte[] secretOf(UUID personId, TwoStepRecord record) {
        return protector.reveal(record.encryptedSecret(), personId.toString());
    }

    private void requirePassword(UUID personId, String password) {
        if (!hasher.matches(password, identity.findPasswordHash(personId).orElse(null))) {
            throw new DomainException(Kind.UNAUTHORIZED, "INVALID_CREDENTIALS", "La contraseña no es correcta.");
        }
    }

    private static void requireAccepted(Outcome outcome) {
        if (outcome == Outcome.LOCKED) {
            throw new DomainException(Kind.TOO_MANY_REQUESTS, "TWO_STEP_LOCKED", "Hiciste demasiados intentos. Espera 15 minutos.");
        }
        if (outcome != Outcome.ACCEPTED) {
            throw invalidCode();
        }
    }

    private static DomainException invalidCode() {
        return new DomainException(Kind.UNAUTHORIZED, "INVALID_TWO_STEP_CODE", "El código no es correcto. Revisa e inténtalo otra vez.");
    }

    private static byte[] hashOf(String recoveryCode) {
        return SecureTokens.hash(RecoveryCodes.normalize(recoveryCode));
    }

    private static String encode(String text) {
        return URLEncoder.encode(text, StandardCharsets.UTF_8).replace("+", "%20");
    }

    /** Warns the owner through another channel, so a stolen session cannot act silently. */
    private void notifyChange(UUID personId, String subject) {
        identity.findVerifiedEmail(personId).ifPresent(address -> Thread.startVirtualThread(() -> {
            try {
                mail.send(new MailSender.Mail(
                        address, subject, subject + " en tu cuenta.\n\nSi no fuiste tú, comunícate con soporte de inmediato."));
            } catch (RuntimeException exception) {
                log.error("Could not send a two-step verification notice", exception);
            }
        }));
    }
}
