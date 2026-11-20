package com.businessplatform.alert.adapter.out;

import com.businessplatform.alert.application.port.PushStore;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class JdbcPushStore implements PushStore {

    private final JdbcTemplate database;

    JdbcPushStore(JdbcTemplate database) {
        this.database = database;
    }

    @Override
    public void save(UUID personId, String endpoint, String p256dh, String auth) {
        database.update(
                """
                INSERT INTO push_subscription (person_id, endpoint, p256dh, auth) VALUES (?, ?, ?, ?)
                ON CONFLICT (endpoint) DO UPDATE SET person_id = excluded.person_id, p256dh = excluded.p256dh, auth = excluded.auth, created_at = now()
                """,
                personId, endpoint, p256dh, auth);
    }

    @Override
    public void remove(UUID personId, String endpoint) {
        database.update("DELETE FROM push_subscription WHERE person_id = ? AND endpoint = ?", personId, endpoint);
    }

    @Override
    public void forget(UUID subscriptionId) {
        database.update("DELETE FROM push_subscription WHERE id = ?", subscriptionId);
    }

    @Override
    public void markSent(UUID subscriptionId) {
        database.update("UPDATE push_subscription SET last_sent_at = now() WHERE id = ?", subscriptionId);
    }

    @Override
    public List<Subscription> of(UUID personId) {
        return database.query(
                "SELECT id, person_id, endpoint, p256dh, auth FROM push_subscription WHERE person_id = ? ORDER BY created_at",
                (row, index) -> new Subscription(
                        row.getObject("id", UUID.class), row.getObject("person_id", UUID.class), row.getString("endpoint"), row.getString("p256dh"),
                        row.getString("auth")),
                personId);
    }

    @Override
    public List<UUID> peopleWithSubscriptions() {
        return database.queryForList("SELECT DISTINCT person_id FROM push_subscription", UUID.class);
    }
}
