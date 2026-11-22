package com.businessplatform.identity.application;

import com.businessplatform.common.DomainException;
import com.businessplatform.identity.AuthenticatedPerson;
import com.businessplatform.identity.IdentityService;
import com.businessplatform.identity.PersonProfile;
import com.businessplatform.identity.application.port.IdentityStore;
import com.businessplatform.identity.application.port.IdentityStore.LoginCandidate;
import com.businessplatform.identity.application.port.PasswordHasher;
import com.businessplatform.identity.domain.PasswordPolicy;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class IdentityUseCases implements IdentityService {

    private final IdentityStore store;
    private final PasswordHasher hasher;
    private final PasswordPolicy policy;
    private final IdentityProperties properties;

    public IdentityUseCases(IdentityStore store, PasswordHasher hasher, IdentityProperties properties) {
        this.store = store;
        this.hasher = hasher;
        this.policy = new PasswordPolicy(properties.minimumPasswordLength());
        this.properties = properties;
    }

    @Override
    @Transactional
    public UUID register(NewPerson person, String password) {
        policy.requireAcceptable(password, person.phone());
        var personId = store.insertPerson(person);
        store.insertCredential(personId, hasher.hash(password), false);
        return personId;
    }

    @Override
    @Transactional
    public InvitedPerson invite(NewPerson person) {
        var existing = store.findProfileByPhone(person.phone());
        if (existing.isPresent()) {
            return new InvitedPerson(existing.get(), Optional.empty());
        }
        var personId = store.insertPerson(person);
        var temporary = PasswordPolicy.temporaryPassword();
        store.insertCredential(personId, hasher.hash(temporary), true);
        var profile = new PersonProfile(personId, person.firstNames(), person.paternalSurname(), person.maternalSurname(), person.phone());
        return new InvitedPerson(profile, Optional.of(temporary));
    }

    @Override
    public void discardRegistration(UUID personId) {
        store.deletePerson(personId);
    }

    @Override
    public PersonProfile profile(UUID personId) {
        return store.findProfile(personId).orElseThrow(DomainException::notFound);
    }

    @Override
    public UUID authenticate(String phone, String password) {
        var candidate = store.findLoginCandidate(phone);
        var passwordMatches = hasher.matches(password, candidate.map(LoginCandidate::passwordHash).orElse(null));
        if (candidate.isEmpty()) {
            throw invalidCredentials();
        }
        var person = candidate.get();
        if (person.lockedUntil() != null && person.lockedUntil().isAfter(Instant.now())) {
            store.recordAccountEvent(person.personId(), "auth.login_blocked");
            throw invalidCredentials();
        }
        if (!passwordMatches) {
            recordFailure(person);
            store.recordAccountEvent(person.personId(), "auth.login_failed");
            throw invalidCredentials();
        }
        store.clearLoginFailures(person.personId());
        store.recordAccountEvent(person.personId(), "auth.login_succeeded");
        return person.personId();
    }

    @Override
    @Transactional
    public void changePassword(AuthenticatedPerson person, String currentPassword, String newPassword) {
        var hash = store.findPasswordHash(person.personId()).orElse(null);
        if (!hasher.matches(currentPassword, hash)) {
            throw invalidCredentials();
        }
        policy.requireAcceptable(newPassword, profile(person.personId()).phone());
        store.updatePassword(person.personId(), hasher.hash(newPassword));
        store.revokeOtherSessions(person.personId(), person.sessionId());
        store.recordAccountEvent(person.personId(), "auth.password_changed");
    }

    @Override
    public void confirmPassword(UUID personId, String password) {
        var candidate = store.findLoginCandidate(profile(personId).phone()).orElseThrow(IdentityUseCases::wrongPassword);
        if (candidate.lockedUntil() != null && candidate.lockedUntil().isAfter(Instant.now())) {
            throw new DomainException(DomainException.Kind.TOO_MANY_REQUESTS, "ACCOUNT_LOCKED", "Hiciste demasiados intentos. Espera unos minutos.");
        }
        if (!hasher.matches(password == null ? "" : password, candidate.passwordHash())) {
            recordFailure(candidate);
            store.recordAccountEvent(personId, "auth.confirmation_failed");
            throw wrongPassword();
        }
        store.clearLoginFailures(personId);
    }

    private static DomainException wrongPassword() {
        return new DomainException(DomainException.Kind.UNAUTHORIZED, "INVALID_CREDENTIALS", "La contraseña no es correcta.");
    }

    private void recordFailure(LoginCandidate person) {
        var failures = person.failedAttempts() + 1;
        if (failures >= properties.maximumFailedAttempts()) {
            store.lockLogin(person.personId(), Instant.now().plus(properties.lockDuration()));
        } else {
            store.setLoginFailures(person.personId(), failures);
        }
    }

    private static DomainException invalidCredentials() {
        return new DomainException(DomainException.Kind.UNAUTHORIZED, "INVALID_CREDENTIALS", "Celular o contraseña incorrectos.");
    }
}
