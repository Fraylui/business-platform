package com.businessplatform.automation.adapter.out;

import com.businessplatform.automation.application.port.RuleStore;
import com.businessplatform.automation.domain.RuleModels.ActionKind;
import com.businessplatform.automation.domain.RuleModels.Condition;
import com.businessplatform.automation.domain.RuleModels.NoticeView;
import com.businessplatform.automation.domain.RuleModels.RuleDraft;
import com.businessplatform.automation.domain.RuleModels.RuleView;
import com.businessplatform.automation.domain.RuleModels.RunOutcome;
import com.businessplatform.automation.domain.RuleModels.RunView;
import com.businessplatform.automation.domain.RuleModels.Trigger;
import com.businessplatform.automation.domain.RuleRules;
import com.businessplatform.tenancy.TenancyService;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

@Repository
class JdbcRuleStore implements RuleStore {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final TypeReference<List<Condition>> CONDITIONS = new TypeReference<>() {};
    private static final String RULE_COLUMNS = "id, name, trigger, conditions, action, enabled, version";

    private final TenancyService tenancy;

    JdbcRuleStore(TenancyService tenancy) {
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
    public List<RuleView> rules(UUID businessId) {
        return jdbc(businessId).query("SELECT " + RULE_COLUMNS + " FROM automation_rule ORDER BY created_at", (row, index) -> rule(row));
    }

    @Override
    public Optional<RuleView> find(UUID businessId, UUID ruleId) {
        return jdbc(businessId).query("SELECT " + RULE_COLUMNS + " FROM automation_rule WHERE id = ?", (row, index) -> rule(row), ruleId).stream().findFirst();
    }

    @Override
    public int count(UUID businessId) {
        var total = jdbc(businessId).queryForObject("SELECT count(*) FROM automation_rule", Integer.class);
        return total == null ? 0 : total;
    }

    @Override
    public UUID insert(UUID businessId, RuleDraft rule, UUID createdBy) {
        return jdbc(businessId).queryForObject(
                "INSERT INTO automation_rule (name, trigger, conditions, action, enabled, created_by) VALUES (?, ?, ?::jsonb, ?, ?, ?) RETURNING id",
                UUID.class, rule.name(), rule.trigger().name(), JSON.writeValueAsString(rule.conditions()), rule.action().name(), rule.enabled(), createdBy);
    }

    @Override
    public boolean update(UUID businessId, UUID ruleId, int version, RuleDraft rule) {
        return jdbc(businessId).update(
                """
                UPDATE automation_rule SET name = ?, trigger = ?, conditions = ?::jsonb, action = ?, enabled = ?, version = version + 1, updated_at = now()
                WHERE id = ? AND version = ?
                """,
                rule.name(), rule.trigger().name(), JSON.writeValueAsString(rule.conditions()), rule.action().name(), rule.enabled(), ruleId, version) == 1;
    }

    @Override
    public boolean delete(UUID businessId, UUID ruleId) {
        return jdbc(businessId).update("DELETE FROM automation_rule WHERE id = ?", ruleId) == 1;
    }

    @Override
    public List<RuleView> enabledFor(UUID businessId, Trigger trigger) {
        return jdbc(businessId).query(
                "SELECT " + RULE_COLUMNS + " FROM automation_rule WHERE enabled AND trigger = ? ORDER BY created_at", (row, index) -> rule(row), trigger.name());
    }

    @Override
    public int notifiedSince(UUID businessId, UUID ruleId, Instant since) {
        var total = jdbc(businessId).queryForObject(
                "SELECT count(*) FROM automation_run WHERE rule_id = ? AND outcome = 'NOTIFIED' AND ran_at >= ?", Integer.class, ruleId, Timestamp.from(since));
        return total == null ? 0 : total;
    }

    @Override
    public boolean recordRun(UUID businessId, UUID ruleId, UUID eventId, RunOutcome outcome, String detail) {
        return jdbc(businessId).update(
                "INSERT INTO automation_run (rule_id, event_id, outcome, detail) VALUES (?, ?, ?, ?) ON CONFLICT (rule_id, event_id) DO NOTHING",
                ruleId, eventId, outcome.name(), detail) == 1;
    }

    @Override
    public void addNotice(UUID businessId, UUID ruleId, UUID eventId, String title, String body) {
        jdbc(businessId).update("INSERT INTO automation_notice (rule_id, event_id, title, body) VALUES (?, ?, ?, ?)", ruleId, eventId, title, body);
    }

    @Override
    public List<RunView> runs(UUID businessId, int limit) {
        return jdbc(businessId).query(
                """
                SELECT r.id, r.rule_id, a.name, r.event_id, e.type, r.outcome, r.detail, r.ran_at
                FROM automation_run r
                JOIN automation_rule a ON a.id = r.rule_id
                LEFT JOIN business_event e ON e.id = r.event_id
                ORDER BY r.ran_at DESC
                LIMIT ?
                """,
                (row, index) -> new RunView(
                        row.getObject("id", UUID.class), row.getObject("rule_id", UUID.class), row.getString("name"), row.getObject("event_id", UUID.class),
                        row.getString("type"), RunOutcome.valueOf(row.getString("outcome")), row.getString("detail"), row.getTimestamp("ran_at").toInstant()),
                limit);
    }

    @Override
    public List<NoticeView> notices(UUID businessId, int limit) {
        return jdbc(businessId).query(
                "SELECT id, rule_id, title, body, created_at FROM automation_notice ORDER BY created_at DESC LIMIT ?",
                (row, index) -> new NoticeView(
                        row.getObject("id", UUID.class), row.getObject("rule_id", UUID.class), row.getString("title"), row.getString("body"),
                        row.getTimestamp("created_at").toInstant()),
                limit);
    }

    private static RuleView rule(ResultSet row) throws SQLException {
        var draft = new RuleDraft(
                row.getString("name"), Trigger.valueOf(row.getString("trigger")), JSON.readValue(row.getString("conditions"), CONDITIONS),
                ActionKind.valueOf(row.getString("action")), row.getBoolean("enabled"));
        return new RuleView(
                row.getObject("id", UUID.class), draft.name(), draft.trigger(), draft.conditions(), draft.action(), draft.enabled(), row.getInt("version"),
                RuleRules.summary(draft));
    }
}
