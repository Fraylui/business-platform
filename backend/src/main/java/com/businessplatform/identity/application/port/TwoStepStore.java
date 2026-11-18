package com.businessplatform.identity.application.port;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TwoStepStore {

    record TwoStepRecord(byte[] encryptedSecret, boolean confirmed, Long lastUsedStep, int failedAttempts, Instant lockedUntil) {}

    boolean isActive(UUID personId);

    /** Holds the row until the transaction ends, so two requests cannot accept the same code. */
    Optional<TwoStepRecord> lock(UUID personId);

    void savePending(UUID personId, byte[] encryptedSecret);

    void confirm(UUID personId, long step, Instant confirmedAt);

    void remove(UUID personId);

    void replaceRecoveryCodes(UUID personId, List<byte[]> codeHashes);

    boolean useRecoveryCode(UUID personId, byte[] codeHash, Instant usedAt);

    void markAccepted(UUID personId, Long step);

    void recordFailure(UUID personId, int failedAttempts, Instant lockedUntil);

    void saveChallenge(UUID personId, byte[] tokenHash, Instant expiresAt);

    Optional<UUID> findChallenge(byte[] tokenHash, Instant now);

    void removeChallenge(UUID personId);
}
