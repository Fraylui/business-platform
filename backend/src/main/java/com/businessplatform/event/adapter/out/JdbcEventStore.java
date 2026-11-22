package com.businessplatform.event.adapter.out;

import com.businessplatform.event.BusinessEvent;
import com.businessplatform.event.BusinessEvents;
import com.businessplatform.event.BusinessEvents.NewEvent;
import com.businessplatform.event.application.EventProcessor;
import com.businessplatform.event.application.port.EventStore;
import com.businessplatform.tenancy.TenancyService;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.context.annotation.Lazy;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

@Repository
class JdbcEventStore implements EventStore, BusinessEvents {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final TypeReference<Map<String, Object>> PAYLOAD = new TypeReference<>() {};

    private final TenancyService tenancy;
    private final EventProcessor processor;

    JdbcEventStore(TenancyService tenancy, @Lazy EventProcessor processor) {
        this.tenancy = tenancy;
        this.processor = processor;
    }

    private JdbcTemplate jdbc(UUID businessId) {
        return tenancy.open(businessId).jdbc();
    }

    @Override
    public void publish(UUID businessId, NewEvent event) {
        insert(businessId, event);
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    processor.wake(businessId);
                }
            });
        } else {
            processor.wake(businessId);
        }
    }

    @Override
    public void insert(UUID businessId, NewEvent event) {
        jdbc(businessId).update(
                "INSERT INTO business_event (type, subject_type, subject_id, actor_id, branch_id, payload) VALUES (?, ?, ?, ?, ?, ?::jsonb)",
                event.type(), event.subjectType(), event.subjectId(), event.actorId(), event.branchId(), JSON.writeValueAsString(event.payload()));
    }

    @Override
    public <T> T inTransaction(UUID businessId, Supplier<T> work) {
        return tenancy.open(businessId).transaction().execute(status -> work.get());
    }

    @Override
    public Optional<Cursor> lockCursor(UUID businessId, String consumer) {
        var jdbc = jdbc(businessId);
        jdbc.update("INSERT INTO event_cursor (consumer) VALUES (?) ON CONFLICT (consumer) DO NOTHING", consumer);
        return jdbc.query(
                        "SELECT last_event_id, failures, retry_at, paused FROM event_cursor WHERE consumer = ? FOR UPDATE SKIP LOCKED",
                        (row, index) -> new Cursor(row.getObject("last_event_id", UUID.class), row.getInt("failures"), instant(row, "retry_at"), row.getBoolean("paused")),
                        consumer)
                .stream().findFirst();
    }

    @Override
    public Optional<BusinessEvent> next(UUID businessId, UUID afterId) {
        if (afterId == null) {
            return jdbc(businessId)
                    .query("SELECT * FROM business_event WHERE occurred_at > now() - interval '1 hour' ORDER BY id LIMIT 1", (row, index) -> event(row))
                    .stream().findFirst();
        }
        return jdbc(businessId).query("SELECT * FROM business_event WHERE id > ? ORDER BY id LIMIT 1", (row, index) -> event(row), afterId).stream().findFirst();
    }

    @Override
    public void advance(UUID businessId, String consumer, UUID eventId) {
        jdbc(businessId).update(
                "UPDATE event_cursor SET last_event_id = ?, failures = 0, retry_at = NULL, last_error = NULL, updated_at = now() WHERE consumer = ?",
                eventId, consumer);
    }

    @Override
    public void recordFailure(UUID businessId, String consumer, String error, Instant retryAt, boolean pause) {
        jdbc(businessId).update(
                "UPDATE event_cursor SET failures = failures + 1, retry_at = ?, paused = paused OR ?, last_error = ?, updated_at = now() WHERE consumer = ?",
                Timestamp.from(retryAt), pause, error, consumer);
    }

    @Override
    public int deleteOlderThan(UUID businessId, Instant cutoff) {
        return jdbc(businessId).update("DELETE FROM business_event WHERE occurred_at < ?", Timestamp.from(cutoff));
    }

    private static BusinessEvent event(ResultSet row) throws SQLException {
        return new BusinessEvent(
                row.getObject("id", UUID.class),
                row.getString("type"),
                instant(row, "occurred_at"),
                row.getString("subject_type"),
                row.getObject("subject_id", UUID.class),
                row.getObject("actor_id", UUID.class),
                row.getObject("branch_id", UUID.class),
                JSON.readValue(row.getString("payload"), PAYLOAD));
    }

    private static Instant instant(ResultSet row, String column) throws SQLException {
        var value = row.getTimestamp(column);
        return value == null ? null : value.toInstant();
    }
}
