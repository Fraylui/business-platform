package com.businessplatform.identity.adapter.out;

import com.businessplatform.identity.application.port.TwoStepStore;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class JdbcTwoStepStore implements TwoStepStore {

    private final JdbcTemplate database;

    JdbcTwoStepStore(JdbcTemplate database) {
        this.database = database;
    }

    @Override
    public boolean isActive(UUID personId) {
        var count = database.queryForObject(
                "SELECT count(*) FROM two_step_secret WHERE person_id = ? AND confirmed_at IS NOT NULL", Integer.class, personId);
        return count != null && count > 0;
    }

    @Override
    public Optional<TwoStepRecord> lock(UUID personId) {
        return database.query(
                        """
                        SELECT encrypted_secret, confirmed_at, last_used_step, failed_attempts, locked_until
                        FROM two_step_secret WHERE person_id = ? FOR UPDATE
                        """,
                        (row, index) -> {
                            var lockedUntil = row.getTimestamp("locked_until");
                            return new TwoStepRecord(
                                    row.getBytes("encrypted_secret"),
                                    row.getTimestamp("confirmed_at") != null,
                                    row.getObject("last_used_step", Long.class),
                                    row.getInt("failed_attempts"),
                                    lockedUntil == null ? null : lockedUntil.toInstant());
                        },
                        personId)
                .stream()
                .findFirst();
    }

    @Override
    public void savePending(UUID personId, byte[] encryptedSecret) {
        database.update(
                """
                INSERT INTO two_step_secret (person_id, encrypted_secret) VALUES (?, ?)
                ON CONFLICT (person_id) DO UPDATE SET encrypted_secret = excluded.encrypted_secret
                WHERE two_step_secret.confirmed_at IS NULL
                """,
                personId,
                encryptedSecret);
    }

    @Override
    public void confirm(UUID personId, long step, Instant confirmedAt) {
        database.update(
                "UPDATE two_step_secret SET confirmed_at = ?, last_used_step = ?, failed_attempts = 0, locked_until = NULL WHERE person_id = ?",
                Timestamp.from(confirmedAt),
                step,
                personId);
    }

    @Override
    public void remove(UUID personId) {
        database.update("DELETE FROM two_step_challenge WHERE person_id = ?", personId);
        database.update("DELETE FROM two_step_recovery_code WHERE person_id = ?", personId);
        database.update("DELETE FROM two_step_secret WHERE person_id = ?", personId);
    }

    @Override
    public void replaceRecoveryCodes(UUID personId, List<byte[]> codeHashes) {
        database.update("DELETE FROM two_step_recovery_code WHERE person_id = ?", personId);
        codeHashes.forEach(hash ->
                database.update("INSERT INTO two_step_recovery_code (code_hash, person_id) VALUES (?, ?)", hash, personId));
    }

    @Override
    public boolean useRecoveryCode(UUID personId, byte[] codeHash, Instant usedAt) {
        return database.update(
                        "UPDATE two_step_recovery_code SET used_at = ? WHERE code_hash = ? AND person_id = ? AND used_at IS NULL",
                        Timestamp.from(usedAt),
                        codeHash,
                        personId)
                == 1;
    }

    @Override
    public void markAccepted(UUID personId, Long step) {
        database.update(
                "UPDATE two_step_secret SET last_used_step = ?, failed_attempts = 0, locked_until = NULL WHERE person_id = ?", step, personId);
    }

    @Override
    public void recordFailure(UUID personId, int failedAttempts, Instant lockedUntil) {
        database.update(
                "UPDATE two_step_secret SET failed_attempts = ?, locked_until = ? WHERE person_id = ?",
                failedAttempts,
                lockedUntil == null ? null : Timestamp.from(lockedUntil),
                personId);
    }

    @Override
    public void saveChallenge(UUID personId, byte[] tokenHash, Instant expiresAt) {
        database.update(
                """
                INSERT INTO two_step_challenge (person_id, token_hash, expires_at) VALUES (?, ?, ?)
                ON CONFLICT (person_id) DO UPDATE SET token_hash = excluded.token_hash, expires_at = excluded.expires_at
                """,
                personId,
                tokenHash,
                Timestamp.from(expiresAt));
    }

    @Override
    public Optional<UUID> findChallenge(byte[] tokenHash, Instant now) {
        return database.queryForList(
                        "SELECT person_id FROM two_step_challenge WHERE token_hash = ? AND expires_at > ?", UUID.class, tokenHash, Timestamp.from(now))
                .stream()
                .findFirst();
    }

    @Override
    public void removeChallenge(UUID personId) {
        database.update("DELETE FROM two_step_challenge WHERE person_id = ?", personId);
    }
}
