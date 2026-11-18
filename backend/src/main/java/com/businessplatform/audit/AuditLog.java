package com.businessplatform.audit;

import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** Writes append-only events into the database of the business where the action happened. */
@Component
public class AuditLog {

    /** Records an event about a person's own account in the central database. */
    public void recordAccountEvent(JdbcTemplate control, UUID personId, String action) {
        recordByUser(control, personId, action, "person", personId.toString());
    }

    public void recordByUser(JdbcTemplate database, UUID actorId, String action, String targetType, String targetId) {
        database.update(
                "INSERT INTO audit_event (actor_type, actor_id, action, target_type, target_id) VALUES ('user', ?, ?, ?, ?)",
                actorId,
                action,
                targetType,
                targetId);
    }
}
