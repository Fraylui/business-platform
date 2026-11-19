package com.businessplatform.commission.adapter.out;

import com.businessplatform.commission.application.port.CommissionStore;
import com.businessplatform.commission.domain.CommissionModels.CommissionBase;
import com.businessplatform.commission.domain.CommissionModels.CommissionPeriod;
import com.businessplatform.commission.domain.CommissionModels.CommissionSettings;
import com.businessplatform.commission.domain.CommissionModels.CommissionEntryView;
import com.businessplatform.commission.domain.CommissionModels.PayMethod;
import com.businessplatform.commission.domain.CommissionModels.CommissionPaymentView;
import com.businessplatform.commission.domain.CommissionModels.CommissionPersonTotal;
import com.businessplatform.commission.domain.CommissionModels.ProductGoesTo;
import com.businessplatform.commission.domain.CommissionModels.RuleKind;
import com.businessplatform.commission.domain.CommissionModels.CommissionRuleView;
import com.businessplatform.commission.domain.CommissionRules;
import com.businessplatform.tenancy.TenancyService;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class JdbcCommissionStore implements CommissionStore {

    /** A business day runs in Lima time; {@code to} is included. */
    private static final String PERIOD = "%s >= (?::date)::timestamp AT TIME ZONE 'America/Lima' AND %s < ((?::date) + 1)::timestamp AT TIME ZONE 'America/Lima'";

    /** Branches are passed as one comma-separated text, or null for all of them. */
    private static final String BRANCHES = "(?::text IS NULL OR %s = ANY(string_to_array(?, ',')::uuid[]))";

    private static final String STAFF_NAME = "nullif(concat_ws(' ', s.first_names, s.paternal_surname), '')";

    private final TenancyService tenancy;

    JdbcCommissionStore(TenancyService tenancy) {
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
    public boolean enabled(UUID businessId) {
        return Boolean.TRUE.equals(jdbc(businessId).queryForObject(
                "SELECT EXISTS (SELECT 1 FROM business_capability WHERE capability = 'STAFF_COMMISSIONS')", Boolean.class));
    }

    @Override
    public CommissionSettings settings(UUID businessId) {
        return jdbc(businessId).queryForObject(
                "SELECT base, product_goes_to, record_payments, period FROM commission_setting",
                (row, index) -> new CommissionSettings(
                        CommissionBase.valueOf(row.getString("base")), ProductGoesTo.valueOf(row.getString("product_goes_to")), row.getBoolean("record_payments"),
                        CommissionPeriod.valueOf(row.getString("period"))));
    }

    @Override
    public void saveSettings(UUID businessId, CommissionSettings settings) {
        jdbc(businessId).update(
                "UPDATE commission_setting SET base = ?, product_goes_to = ?, record_payments = ?, period = ?",
                settings.base().name(), settings.productGoesTo().name(), settings.recordPayments(), settings.period().name());
    }

    @Override
    public boolean productExists(UUID businessId, UUID productId) {
        return Boolean.TRUE.equals(jdbc(businessId).queryForObject("SELECT EXISTS (SELECT 1 FROM product WHERE id = ?)", Boolean.class, productId));
    }

    @Override
    public boolean isService(UUID businessId, UUID productId) {
        return Boolean.TRUE.equals(jdbc(businessId).queryForObject("SELECT kind = 'SERVICE' FROM product WHERE id = ?", Boolean.class, productId));
    }

    @Override
    public boolean activeStaff(UUID businessId, UUID personId) {
        return Boolean.TRUE.equals(jdbc(businessId).queryForObject(
                "SELECT EXISTS (SELECT 1 FROM staff_member WHERE person_id = ? AND status = 'active')", Boolean.class, personId));
    }

    @Override
    public Optional<String> staffName(UUID businessId, UUID personId) {
        return jdbc(businessId).queryForList("SELECT " + STAFF_NAME + " FROM staff_member s WHERE s.person_id = ?", String.class, personId).stream().findFirst();
    }

    @Override
    public void insertRule(UUID businessId, UUID productId, UUID personId, RuleKind kind, Integer basisPoints, Long amountCents, UUID setBy) {
        jdbc(businessId).update(
                "INSERT INTO commission_rule (product_id, person_id, kind, basis_points, amount_cents, set_by) VALUES (?, ?::uuid, ?, ?, ?, ?)",
                productId, personId, kind.name(), basisPoints, amountCents, setBy);
    }

    @Override
    public List<CommissionRuleView> rules(UUID businessId, UUID productId) {
        return jdbc(businessId).query(
                """
                SELECT r.person_id, r.kind, r.basis_points, r.amount_cents, %s AS person_name
                FROM (SELECT DISTINCT ON (person_id) * FROM commission_rule WHERE product_id = ? ORDER BY person_id, set_at DESC, id DESC) r
                LEFT JOIN staff_member s ON s.person_id = r.person_id
                WHERE r.kind <> 'NONE'
                ORDER BY r.person_id IS NOT NULL, person_name
                """.formatted(STAFF_NAME),
                (row, index) -> {
                    var points = row.getObject("basis_points", Integer.class);
                    return new CommissionRuleView(
                            row.getObject("person_id", UUID.class), row.getString("person_name"), RuleKind.valueOf(row.getString("kind")),
                            points == null ? null : CommissionRules.percent(points), row.getObject("amount_cents", Long.class));
                },
                productId);
    }

    @Override
    public Optional<ActiveRule> ruleFor(UUID businessId, UUID productId, UUID personId) {
        return jdbc(businessId).query(
                        """
                        SELECT kind, basis_points, amount_cents FROM (
                            SELECT DISTINCT ON (person_id) * FROM commission_rule
                            WHERE product_id = ? AND (person_id IS NULL OR person_id = ?)
                            ORDER BY person_id, set_at DESC, id DESC) r
                        WHERE kind <> 'NONE'
                        ORDER BY person_id IS NULL
                        LIMIT 1
                        """,
                        (row, index) -> new ActiveRule(
                                RuleKind.valueOf(row.getString("kind")), row.getObject("basis_points", Integer.class), row.getObject("amount_cents", Long.class)),
                        productId, personId)
                .stream()
                .findFirst();
    }

    @Override
    public void insertEntry(UUID businessId, NewEntry entry) {
        jdbc(businessId).update(
                """
                INSERT INTO commission_entry (sale_line_id, sale_return_id, person_id, branch_id, base_cents, kind, basis_points, amount_cents)
                VALUES (?, ?::uuid, ?, ?, ?, ?, ?, ?)
                """,
                entry.saleLineId(), entry.returnId(), entry.personId(), entry.branchId(), entry.baseCents(), entry.kind().name(), entry.basisPoints(),
                entry.amountCents());
    }

    @Override
    public Optional<Earned> earnedBy(UUID businessId, UUID saleLineId) {
        return jdbc(businessId).query(
                        """
                        SELECT e.person_id, e.branch_id, e.base_cents, e.kind, e.basis_points, e.amount_cents,
                               coalesce((SELECT -sum(r.amount_cents) FROM commission_entry r WHERE r.sale_line_id = e.sale_line_id AND r.sale_return_id IS NOT NULL), 0) AS taken
                        FROM commission_entry e WHERE e.sale_line_id = ? AND e.sale_return_id IS NULL
                        """,
                        (row, index) -> new Earned(
                                row.getObject("person_id", UUID.class), row.getObject("branch_id", UUID.class), row.getLong("base_cents"),
                                RuleKind.valueOf(row.getString("kind")), row.getObject("basis_points", Integer.class), row.getLong("amount_cents"),
                                row.getLong("taken")),
                        saleLineId)
                .stream()
                .findFirst();
    }

    @Override
    public List<CommissionPersonTotal> totals(UUID businessId, LocalDate from, LocalDate to, Set<UUID> branches, UUID person) {
        var branchList = joined(branches);
        return jdbc(businessId).query(
                """
                WITH earned AS (
                    SELECT person_id, sum(amount_cents) AS amount, count(*) FILTER (WHERE sale_return_id IS NULL) AS lines
                    FROM commission_entry e WHERE %s AND %s GROUP BY person_id),
                paid AS (
                    SELECT person_id, sum(amount_cents) AS amount FROM commission_payment p WHERE %s AND %s GROUP BY person_id),
                owed AS (
                    SELECT person_id, sum(amount_cents) AS amount FROM (
                        SELECT person_id, amount_cents FROM commission_entry e WHERE %s
                        UNION ALL SELECT person_id, -amount_cents FROM commission_payment p WHERE %s) x
                    GROUP BY person_id)
                SELECT s.person_id, %s AS name, coalesce(earned.amount, 0) AS earned, coalesce(paid.amount, 0) AS paid,
                       coalesce(owed.amount, 0) AS owed, coalesce(earned.lines, 0) AS lines
                FROM staff_member s
                LEFT JOIN earned ON earned.person_id = s.person_id
                LEFT JOIN paid ON paid.person_id = s.person_id
                LEFT JOIN owed ON owed.person_id = s.person_id
                WHERE (earned.person_id IS NOT NULL OR paid.person_id IS NOT NULL OR coalesce(owed.amount, 0) <> 0)
                  AND (?::uuid IS NULL OR s.person_id = ?::uuid)
                ORDER BY earned DESC, name
                """.formatted(
                        PERIOD.formatted("e.recorded_at", "e.recorded_at"), BRANCHES.formatted("e.branch_id"),
                        PERIOD.formatted("p.paid_at", "p.paid_at"), BRANCHES.formatted("p.branch_id"),
                        BRANCHES.formatted("e.branch_id"), BRANCHES.formatted("p.branch_id"), STAFF_NAME),
                (row, index) -> new CommissionPersonTotal(
                        row.getObject("person_id", UUID.class), row.getString("name"), row.getLong("earned"), row.getLong("paid"), row.getLong("owed"),
                        row.getInt("lines")),
                from, to, branchList, branchList, from, to, branchList, branchList, branchList, branchList, branchList, branchList, person, person);
    }

    @Override
    public List<CommissionEntryView> entries(UUID businessId, UUID personId, LocalDate from, LocalDate to, Set<UUID> branches) {
        var branchList = joined(branches);
        return jdbc(businessId).query(
                """
                SELECT e.id, e.recorded_at, e.base_cents, e.kind, e.basis_points, e.amount_cents, e.sale_return_id, l.sale_id, l.product_name, sa.number
                FROM commission_entry e
                JOIN sale_line l ON l.id = e.sale_line_id
                JOIN sale sa ON sa.id = l.sale_id
                WHERE e.person_id = ? AND %s AND %s
                ORDER BY e.recorded_at DESC, e.id DESC
                LIMIT 500
                """.formatted(PERIOD.formatted("e.recorded_at", "e.recorded_at"), BRANCHES.formatted("e.branch_id")),
                (row, index) -> {
                    var points = row.getObject("basis_points", Integer.class);
                    return new CommissionEntryView(
                            row.getObject("id", UUID.class), row.getObject("sale_id", UUID.class), "CI-%08d".formatted(row.getLong("number")),
                            row.getTimestamp("recorded_at").toInstant(), row.getString("product_name"), row.getLong("base_cents"),
                            RuleKind.valueOf(row.getString("kind")), points == null ? null : CommissionRules.percent(points), row.getLong("amount_cents"),
                            row.getObject("sale_return_id") != null);
                },
                personId, from, to, branchList, branchList);
    }

    @Override
    public List<CommissionPaymentView> payments(UUID businessId, UUID personId, LocalDate from, LocalDate to, Set<UUID> branches) {
        var branchList = joined(branches);
        return jdbc(businessId).query(
                """
                SELECT p.id, p.method, p.amount_cents, p.paid_at, p.note, %s AS paid_by_name
                FROM commission_payment p LEFT JOIN staff_member s ON s.person_id = p.paid_by
                WHERE p.person_id = ? AND %s AND %s
                ORDER BY p.paid_at DESC
                """.formatted(STAFF_NAME, PERIOD.formatted("p.paid_at", "p.paid_at"), BRANCHES.formatted("p.branch_id")),
                (row, index) -> new CommissionPaymentView(
                        row.getObject("id", UUID.class), PayMethod.valueOf(row.getString("method")), row.getLong("amount_cents"),
                        row.getTimestamp("paid_at").toInstant(), row.getString("paid_by_name"), row.getString("note")),
                personId, from, to, branchList, branchList);
    }

    @Override
    public long lockOwed(UUID businessId, UUID personId) {
        jdbc(businessId).queryForList("SELECT person_id FROM staff_member WHERE person_id = ? FOR UPDATE", UUID.class, personId);
        return owed(businessId, personId);
    }

    @Override
    public long owed(UUID businessId, UUID personId) {
        var owed = jdbc(businessId).queryForObject(
                """
                SELECT coalesce((SELECT sum(amount_cents) FROM commission_entry WHERE person_id = ?), 0)
                     - coalesce((SELECT sum(amount_cents) FROM commission_payment WHERE person_id = ?), 0)
                """,
                Long.class, personId, personId);
        return owed == null ? 0 : owed;
    }

    @Override
    public void insertPayment(UUID businessId, UUID paymentId, UUID personId, UUID branchId, PayMethod method, long amountCents, String note, UUID paidBy) {
        jdbc(businessId).update(
                "INSERT INTO commission_payment (id, person_id, branch_id, method, amount_cents, note, paid_by) VALUES (?, ?, ?, ?, ?, ?, ?)",
                paymentId, personId, branchId, method.name(), amountCents, note, paidBy);
    }

    @Override
    public boolean branchExists(UUID businessId, UUID branchId) {
        return Boolean.TRUE.equals(jdbc(businessId).queryForObject("SELECT EXISTS (SELECT 1 FROM branch WHERE id = ?)", Boolean.class, branchId));
    }

    private static String joined(Set<UUID> branches) {
        return branches == null ? null : branches.stream().map(UUID::toString).collect(Collectors.joining(","));
    }
}
