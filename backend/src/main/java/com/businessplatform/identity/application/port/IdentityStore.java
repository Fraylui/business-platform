package com.businessplatform.identity.application.port;

import com.businessplatform.identity.IdentityService.NewPerson;
import com.businessplatform.identity.PersonProfile;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/** Everything the identity rules need to remember, without saying how it is stored. */
public interface IdentityStore {

    record LoginCandidate(UUID personId, String passwordHash, int failedAttempts, Instant lockedUntil) {}

    record ActiveSession(UUID sessionId, UUID personId, boolean mustChangePassword, Instant lastSeen, Instant absoluteExpiry) {}

    record AccountToken(UUID personId, String email) {}

    record RecoveryTarget(UUID personId, String email) {}

    UUID insertPerson(NewPerson person);

    void insertCredential(UUID personId, String passwordHash, boolean mustChangePassword);

    void deletePerson(UUID personId);

    Optional<PersonProfile> findProfile(UUID personId);

    Optional<PersonProfile> findProfileByPhone(String phone);

    Optional<LoginCandidate> findLoginCandidate(String phone);

    Optional<String> findPasswordHash(UUID personId);

    void clearLoginFailures(UUID personId);

    void setLoginFailures(UUID personId, int failures);

    void lockLogin(UUID personId, Instant until);

    void updatePassword(UUID personId, String passwordHash);

    void replacePassword(UUID personId, String passwordHash, boolean mustChangePassword);

    void recordAccountEvent(UUID personId, String action);

    void insertSession(byte[] tokenHash, UUID personId, Instant idleExpiry, Instant absoluteExpiry);

    Optional<ActiveSession> findActiveSession(byte[] tokenHash);

    void touchSession(UUID sessionId, Instant idleExpiry);

    void revokeSession(UUID sessionId);

    void revokeOtherSessions(UUID personId, UUID keptSessionId);

    void revokeAllSessions(UUID personId);

    void insertToken(byte[] tokenHash, UUID personId, String purpose, String email, Instant expiresAt);

    /** Locks a usable token until the surrounding transaction ends. */
    Optional<AccountToken> lockUsableToken(byte[] tokenHash, String purpose);

    void markTokensUsed(UUID personId, String purpose);

    void markAllTokensUsed(UUID personId);

    int countTokensInTheLastHour(UUID personId, String purpose);

    Optional<RecoveryTarget> findRecoveryTarget(String phone);

    Optional<String> findVerifiedEmail(UUID personId);

    void saveVerifiedEmail(UUID personId, String email);
}
