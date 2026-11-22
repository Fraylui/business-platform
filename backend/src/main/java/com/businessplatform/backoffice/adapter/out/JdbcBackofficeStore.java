package com.businessplatform.backoffice.adapter.out;

import com.businessplatform.audit.AuditLog;
import com.businessplatform.backoffice.application.port.BackofficeStore;
import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.support.TransactionTemplate;

@Repository
class JdbcBackofficeStore implements BackofficeStore {

    /** The owner is whoever registered the business: its first membership. */
    private static final String BUSINESSES = """
            SELECT t.id, t.trade_name, t.district_code, (t.created_at AT TIME ZONE 'America/Lima')::date AS created_on, t.held_at, t.hold_reason,
                   s.price_cents, s.paid_until, s.note, o.phone AS owner_phone,
                   concat_ws(' ', o.first_names, o.paternal_surname, o.maternal_surname) AS owner_name
            FROM tenant t
            LEFT JOIN subscription s ON s.tenant_id = t.id
            LEFT JOIN LATERAL (
                SELECT p.phone, p.first_names, p.paternal_surname, p.maternal_surname FROM membership m JOIN person p ON p.id = m.person_id
                WHERE m.tenant_id = t.id ORDER BY m.created_at, m.person_id LIMIT 1) o ON true
            WHERE t.status = 'active'
            """;

    private final JdbcTemplate control;
    private final TransactionTemplate transaction;
    private final AuditLog audit;

    JdbcBackofficeStore(JdbcTemplate control, TransactionTemplate transaction, AuditLog audit) {
        this.control = control;
        this.transaction = transaction;
        this.audit = audit;
    }

    @Override
    public boolean isOperator(UUID personId) {
        return Boolean.TRUE.equals(control.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM platform_operator o JOIN person p ON p.id = o.person_id WHERE o.person_id = ? AND p.status = 'active')",
                Boolean.class, personId));
    }

    @Override
    public int addOperators(List<String> phones) {
        if (phones.isEmpty()) {
            return 0;
        }
        control.update("INSERT INTO platform_operator (person_id) SELECT id FROM person WHERE phone = ANY (?) ON CONFLICT DO NOTHING",
                (Object) phones.toArray(String[]::new));
        var count = control.queryForObject("SELECT count(*) FROM platform_operator o JOIN person p ON p.id = o.person_id WHERE p.phone = ANY (?)",
                Integer.class, (Object) phones.toArray(String[]::new));
        return count == null ? 0 : count;
    }

    @Override
    public PlatformSettings settings() {
        return control.queryForObject("SELECT trial_days, grace_days, default_price_cents, payment_instructions FROM platform_setting",
                (row, i) -> new PlatformSettings(row.getInt("trial_days"), row.getInt("grace_days"), row.getLong("default_price_cents"),
                        row.getString("payment_instructions")));
    }

    @Override
    public void saveSettings(PlatformSettings settings) {
        control.update("""
                UPDATE platform_setting SET trial_days = ?, grace_days = ?, default_price_cents = ?, payment_instructions = ?, updated_at = now()
                """, settings.trialDays(), settings.graceDays(), settings.defaultPriceCents(), settings.paymentInstructions());
    }

    @Override
    public List<PanelBusinessRow> businesses() {
        return control.query(BUSINESSES, JdbcBackofficeStore::business);
    }

    @Override
    public Optional<PanelBusinessRow> business(UUID businessId) {
        return control.query(BUSINESSES + " AND t.id = ?", JdbcBackofficeStore::business, businessId).stream().findFirst();
    }

    private static PanelBusinessRow business(ResultSet row, int index) throws SQLException {
        var held = row.getTimestamp("held_at");
        return new PanelBusinessRow(row.getObject("id", UUID.class), row.getString("trade_name"), row.getString("district_code"),
                row.getObject("created_on", LocalDate.class), held == null ? null : held.toInstant(), row.getString("hold_reason"),
                row.getObject("price_cents", Long.class), row.getObject("paid_until", LocalDate.class), row.getString("note"),
                emptyToNull(row.getString("owner_name")), row.getString("owner_phone"));
    }

    @Override
    public List<SubscriptionPayment> payments(UUID businessId) {
        return control.query("""
                SELECT sp.id, sp.amount_cents, sp.method, sp.paid_on, sp.covers_until, sp.reference, sp.recorded_at,
                       concat_ws(' ', p.first_names, p.paternal_surname) AS recorded_by
                FROM subscription_payment sp JOIN person p ON p.id = sp.recorded_by
                WHERE sp.tenant_id = ? ORDER BY sp.paid_on DESC, sp.recorded_at DESC
                """, (row, i) -> new SubscriptionPayment(row.getObject("id", UUID.class), row.getLong("amount_cents"), row.getString("method"),
                row.getObject("paid_on", LocalDate.class), row.getObject("covers_until", LocalDate.class), row.getString("reference"),
                row.getString("recorded_by"), row.getTimestamp("recorded_at").toInstant()), businessId);
    }

    @Override
    public boolean recordPayment(UUID businessId, NewSubscriptionPayment payment, UUID operatorId) {
        return Boolean.TRUE.equals(transaction.execute(status -> {
            var inserted = control.update("""
                    INSERT INTO subscription_payment (id, tenant_id, amount_cents, method, paid_on, covers_until, reference, recorded_by)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?) ON CONFLICT (id) DO NOTHING
                    """, payment.id(), businessId, payment.amountCents(), payment.method(), Date.valueOf(payment.paidOn()),
                    Date.valueOf(payment.coversUntil()), payment.reference(), operatorId);
            if (inserted == 0) {
                return false;
            }
            control.update("""
                    INSERT INTO subscription (tenant_id, paid_until) VALUES (?, ?)
                    ON CONFLICT (tenant_id) DO UPDATE SET paid_until = greatest(subscription.paid_until, excluded.paid_until), updated_at = now()
                    """, businessId, Date.valueOf(payment.coversUntil()));
            return true;
        }));
    }

    @Override
    public void saveTerms(UUID businessId, Long priceCents, String note) {
        control.update("""
                INSERT INTO subscription (tenant_id, price_cents, note) VALUES (?, ?, ?)
                ON CONFLICT (tenant_id) DO UPDATE SET price_cents = excluded.price_cents, note = excluded.note, updated_at = now()
                """, businessId, priceCents, note);
    }

    @Override
    public long collectedBetween(LocalDate from, LocalDate until) {
        var total = control.queryForObject("SELECT coalesce(sum(amount_cents), 0) FROM subscription_payment WHERE paid_on >= ? AND paid_on < ?",
                Long.class, Date.valueOf(from), Date.valueOf(until));
        return total == null ? 0 : total;
    }

    @Override
    public void audit(UUID operatorId, String action, UUID businessId) {
        audit.recordByUser(control, operatorId, action, businessId == null ? "platform" : "business", businessId == null ? null : businessId.toString());
    }

    private static String emptyToNull(String text) {
        return text == null || text.isBlank() ? null : text;
    }
}
