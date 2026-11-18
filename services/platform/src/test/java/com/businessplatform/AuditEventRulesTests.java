package com.businessplatform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;

@SpringBootTest
@Import(EmbeddedDatabaseConfiguration.class)
class AuditEventRulesTests {

    private static final String INSERT_SYSTEM_EVENT =
            "INSERT INTO audit_event (actor_type, action, target_type) VALUES ('system', ?, 'platform')";

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void runsOnPostgresqlEighteen() {
        var version = jdbc.queryForObject("SHOW server_version", String.class);

        assertThat(version).startsWith("18.");
    }

    @Test
    void acceptsNewEvents() {
        assertThat(jdbc.update(INSERT_SYSTEM_EVENT, "platform.started")).isEqualTo(1);
    }

    @Test
    void rejectsChangesToRecordedEvents() {
        jdbc.update(INSERT_SYSTEM_EVENT, "event.to.protect");

        assertThatThrownBy(() -> jdbc.update("UPDATE audit_event SET action = 'changed'"))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("append-only");
        assertThatThrownBy(() -> jdbc.update("DELETE FROM audit_event"))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("append-only");
        assertThatThrownBy(() -> jdbc.execute("TRUNCATE audit_event"))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("append-only");
    }

    @Test
    void requiresAnActorForPeople() {
        assertThatThrownBy(() -> jdbc.update(
                        "INSERT INTO audit_event (actor_type, action, target_type) VALUES ('user', 'sale.voided', 'sale')"))
                .isInstanceOf(DataAccessException.class);
    }
}
