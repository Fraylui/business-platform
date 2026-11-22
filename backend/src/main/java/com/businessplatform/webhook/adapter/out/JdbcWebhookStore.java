package com.businessplatform.webhook.adapter.out;

import com.businessplatform.tenancy.TenancyService;
import com.businessplatform.webhook.application.port.WebhookStore;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class JdbcWebhookStore implements WebhookStore {

    private final TenancyService tenancy;

    JdbcWebhookStore(TenancyService tenancy) {
        this.tenancy = tenancy;
    }

    private JdbcTemplate jdbc(UUID businessId) {
        return tenancy.open(businessId).jdbc();
    }

    @Override
    public <T> T inTransaction(UUID businessId, Supplier<T> work) {
        return tenancy.open(businessId).transaction().execute(status -> work.get());
    }

    @Override
    public List<Endpoint> endpoints(UUID businessId) {
        return jdbc(businessId).query(
                "SELECT id, url, event_types, enabled, created_at FROM webhook_endpoint ORDER BY created_at",
                (row, index) -> new Endpoint(
                        row.getObject("id", UUID.class), row.getString("url"), Arrays.asList((String[]) row.getArray("event_types").getArray()),
                        row.getBoolean("enabled"), row.getTimestamp("created_at").toInstant()));
    }

    @Override
    public int count(UUID businessId) {
        var total = jdbc(businessId).queryForObject("SELECT count(*) FROM webhook_endpoint", Integer.class);
        return total == null ? 0 : total;
    }

    @Override
    public void insert(UUID businessId, UUID id, String url, byte[] secretSealed, List<String> eventTypes, UUID createdBy) {
        jdbc(businessId).update(
                "INSERT INTO webhook_endpoint (id, url, secret_sealed, event_types, created_by) VALUES (?, ?, ?, ?, ?)",
                id, url, secretSealed, eventTypes.toArray(String[]::new), createdBy);
    }

    @Override
    public boolean setEnabled(UUID businessId, UUID endpointId, boolean enabled) {
        return jdbc(businessId).update("UPDATE webhook_endpoint SET enabled = ? WHERE id = ?", enabled, endpointId) == 1;
    }

    @Override
    public boolean delete(UUID businessId, UUID endpointId) {
        return jdbc(businessId).update("DELETE FROM webhook_endpoint WHERE id = ?", endpointId) == 1;
    }

    @Override
    public Optional<byte[]> secretOf(UUID businessId, UUID endpointId) {
        return jdbc(businessId).query("SELECT secret_sealed FROM webhook_endpoint WHERE id = ?", (row, index) -> row.getBytes(1), endpointId).stream().findFirst();
    }

    @Override
    public int enqueue(UUID businessId, UUID eventId, String eventType, String body) {
        return jdbc(businessId).update(
                """
                INSERT INTO webhook_delivery (endpoint_id, event_id, event_type, body)
                SELECT id, ?, ?, ? FROM webhook_endpoint WHERE enabled AND ? = ANY (event_types)
                ON CONFLICT (endpoint_id, event_id) DO NOTHING
                """,
                eventId, eventType, body, eventType);
    }

    @Override
    public List<Due> takeDue(UUID businessId, int limit, Instant leaseUntil) {
        var jdbc = jdbc(businessId);
        var due = jdbc.query(
                """
                SELECT d.id, d.endpoint_id, e.url, e.secret_sealed, d.event_id, d.event_type, d.body, d.attempts
                FROM webhook_delivery d JOIN webhook_endpoint e ON e.id = d.endpoint_id
                WHERE d.status IN ('PENDING', 'FAILED') AND d.next_attempt_at <= now() AND e.enabled
                ORDER BY d.next_attempt_at
                LIMIT ?
                FOR UPDATE OF d SKIP LOCKED
                """,
                (row, index) -> new Due(
                        row.getObject("id", UUID.class), row.getObject("endpoint_id", UUID.class), row.getString("url"), row.getBytes("secret_sealed"),
                        row.getObject("event_id", UUID.class), row.getString("event_type"), row.getString("body"), row.getInt("attempts")),
                limit);
        for (var item : due) {
            jdbc.update("UPDATE webhook_delivery SET next_attempt_at = ? WHERE id = ?", Timestamp.from(leaseUntil), item.id());
        }
        return due;
    }

    @Override
    public void succeeded(UUID businessId, UUID deliveryId, int responseCode) {
        jdbc(businessId).update(
                "UPDATE webhook_delivery SET status = 'SUCCEEDED', attempts = attempts + 1, response_code = ?, last_attempt_at = now() WHERE id = ?",
                responseCode, deliveryId);
    }

    @Override
    public void failed(UUID businessId, UUID deliveryId, Integer responseCode, Instant nextAttemptAt) {
        jdbc(businessId).update(
                "UPDATE webhook_delivery SET status = 'FAILED', attempts = attempts + 1, response_code = ?, last_attempt_at = now(), next_attempt_at = ? WHERE id = ?",
                responseCode, Timestamp.from(nextAttemptAt), deliveryId);
    }

    @Override
    public void gaveUp(UUID businessId, UUID deliveryId, Integer responseCode) {
        jdbc(businessId).update(
                "UPDATE webhook_delivery SET status = 'GAVE_UP', attempts = attempts + 1, response_code = ?, last_attempt_at = now() WHERE id = ?",
                responseCode, deliveryId);
    }

    @Override
    public List<Delivery> recent(UUID businessId, int limit) {
        return jdbc(businessId).query(
                """
                SELECT d.id, d.endpoint_id, e.url, d.event_id, d.event_type, d.status, d.attempts, d.response_code, d.last_attempt_at
                FROM webhook_delivery d JOIN webhook_endpoint e ON e.id = d.endpoint_id
                ORDER BY d.created_at DESC LIMIT ?
                """,
                (row, index) -> delivery(row), limit);
    }

    private static Delivery delivery(ResultSet row) throws SQLException {
        var code = row.getObject("response_code", Integer.class);
        var last = row.getTimestamp("last_attempt_at");
        return new Delivery(
                row.getObject("id", UUID.class), row.getObject("endpoint_id", UUID.class), row.getString("url"), row.getObject("event_id", UUID.class),
                row.getString("event_type"), row.getString("status"), row.getInt("attempts"), code, last == null ? null : last.toInstant());
    }
}
