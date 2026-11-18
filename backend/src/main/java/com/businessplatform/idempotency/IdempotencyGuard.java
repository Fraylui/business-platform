package com.businessplatform.idempotency;

import com.businessplatform.common.DomainException;
import com.businessplatform.tenancy.TenancyService;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

/**
 * Runs an operation at most once per key. The result is saved in the same transaction as the
 * operation, so a retry after a lost connection returns the first answer instead of repeating it.
 */
@Service
public class IdempotencyGuard {

    private static final Pattern VALID_KEY = Pattern.compile("^[A-Za-z0-9_-]{16,128}$");

    private final TenancyService tenancy;
    private final ObjectMapper json;

    IdempotencyGuard(TenancyService tenancy, ObjectMapper json) {
        this.tenancy = tenancy;
        this.json = json;
    }

    private record StoredResult(byte[] requestHash, String response) {}

    public <T> T run(
            UUID businessId, UUID personId, String key, String operation, Object request, Class<T> resultType, Supplier<T> work) {
        if (key == null) {
            return work.get();
        }
        if (!VALID_KEY.matcher(key).matches()) {
            throw new DomainException(DomainException.Kind.INVALID, "INVALID_IDEMPOTENCY_KEY", "La solicitud no se pudo identificar.");
        }
        var requestHash = fingerprint(operation, request);
        var database = tenancy.open(businessId);
        return database.transaction().execute(status -> {
            var jdbc = database.jdbc();
            jdbc.query("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))", row -> {}, personId + ":" + key);
            var stored = jdbc.query(
                    "SELECT request_hash, response::text AS response FROM idempotency_record WHERE person_id = ? AND idempotency_key = ?",
                    (row, index) -> new StoredResult(row.getBytes("request_hash"), row.getString("response")),
                    personId,
                    key);
            if (!stored.isEmpty()) {
                if (!MessageDigest.isEqual(stored.getFirst().requestHash(), requestHash)) {
                    throw new DomainException(
                            DomainException.Kind.UNPROCESSABLE, "IDEMPOTENCY_KEY_REUSED", "Esta solicitud ya se usó con otros datos.");
                }
                return json.readValue(stored.getFirst().response(), resultType);
            }
            var result = work.get();
            jdbc.update(
                    "INSERT INTO idempotency_record (person_id, idempotency_key, request_hash, response) VALUES (?, ?, ?, ?::jsonb)",
                    personId,
                    key,
                    requestHash,
                    json.writeValueAsString(result));
            jdbc.update("DELETE FROM idempotency_record WHERE created_at < now() - interval '7 days'");
            return result;
        });
    }

    private byte[] fingerprint(String operation, Object request) {
        try {
            var digest = MessageDigest.getInstance("SHA-256");
            digest.update(operation.getBytes(StandardCharsets.UTF_8));
            return digest.digest(json.writeValueAsBytes(request));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is required", exception);
        }
    }
}
