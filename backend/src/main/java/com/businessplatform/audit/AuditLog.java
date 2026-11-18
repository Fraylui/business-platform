package com.businessplatform.audit;

import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** Writes append-only events into the database of the business where the action happened. */
@Component
public class AuditLog {

    public void recordByUser(JdbcTemplate database, UUID actorId, String action, String targetType, String targetId) {
        database.update(
                "INSERT INTO audit_event (actor_type, actor_id, action, target_type, target_id) VALUES ('user', ?, ?, ?, ?)",
                actorId,
                action,
                targetType,
                targetId);
    }
}
