package com.businessplatform.alert.adapter.out;

import com.businessplatform.alert.application.port.AlertStore;
import com.businessplatform.alert.domain.AlertModels.AlertKind;
import com.businessplatform.alert.domain.AlertModels.AlertSettings;
import com.businessplatform.alert.domain.AlertModels.NrusCategory;
import com.businessplatform.tenancy.TenancyService;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class JdbcAlertStore implements AlertStore {

    private final TenancyService tenancy;

    JdbcAlertStore(TenancyService tenancy) {
        this.tenancy = tenancy;
    }

    private JdbcTemplate jdbc(UUID businessId) {
        return tenancy.open(businessId).jdbc();
    }

    @Override
    public boolean branchExists(UUID businessId, UUID branchId) {
        return Boolean.TRUE.equals(jdbc(businessId).queryForObject("SELECT EXISTS (SELECT 1 FROM branch WHERE id = ?)", Boolean.class, branchId));
    }

    @Override
    public boolean usesWorkOrders(UUID businessId) {
        return Boolean.TRUE.equals(jdbc(businessId).queryForObject(
                "SELECT EXISTS (SELECT 1 FROM business_capability WHERE capability = 'WORK_ORDERS')", Boolean.class));
    }

    @Override
    public AlertSettings settings(UUID businessId) {
        return jdbc(businessId).queryForObject(
                "SELECT a.*, i.expiry_alert_days FROM alert_setting a CROSS JOIN inventory_setting i",
                (row, index) -> {
                    var category = row.getString("nrus_category");
                    return new AlertSettings(
                            row.getBoolean("low_stock"), row.getBoolean("expiring"), row.getInt("overdue_credit_days"), row.getBoolean("wallet_pending"),
                            row.getInt("supplier_due_days"), row.getBoolean("layaway_overdue"), row.getBoolean("work_order_late"),
                            category == null ? null : NrusCategory.valueOf(category), row.getObject("daily_summary_hour", Integer.class),
                            row.getInt("expiry_alert_days"));
                });
    }

    @Override
    public void saveSettings(UUID businessId, AlertSettings settings) {
        jdbc(businessId).update(
                """
                UPDATE alert_setting SET low_stock = ?, expiring = ?, overdue_credit_days = ?, wallet_pending = ?, supplier_due_days = ?, layaway_overdue = ?,
                                         work_order_late = ?, nrus_category = ?, daily_summary_hour = ?
                """,
                settings.lowStock(), settings.expiring(), settings.overdueCreditDays(), settings.walletPending(), settings.supplierDueDays(),
                settings.layawayOverdue(), settings.workOrderLate(), settings.nrusCategory() == null ? null : settings.nrusCategory().name(),
                settings.dailySummaryHour());
    }

    @Override
    public Set<AlertKind> muted(UUID businessId, UUID personId) {
        var kinds = new HashSet<AlertKind>();
        for (var kind : jdbc(businessId).queryForList("SELECT kind FROM alert_mute WHERE person_id = ?", String.class, personId)) {
            try {
                kinds.add(AlertKind.valueOf(kind));
            } catch (IllegalArgumentException retired) {
                // A kind that no longer exists is simply ignored.
            }
        }
        return kinds;
    }

    @Override
    public void mute(UUID businessId, UUID personId, AlertKind kind, boolean muted) {
        if (muted) {
            jdbc(businessId).update("INSERT INTO alert_mute (person_id, kind) VALUES (?, ?) ON CONFLICT DO NOTHING", personId, kind.name());
        } else {
            jdbc(businessId).update("DELETE FROM alert_mute WHERE person_id = ? AND kind = ?", personId, kind.name());
        }
    }

    /** Runs a query that returns one name per row, ordered, and keeps the total and the first three. */
    private Found found(UUID businessId, String sql, Object... values) {
        var names = new ArrayList<String>();
        var total = new int[] {0};
        jdbc(businessId).query(
                "SELECT name, count(*) OVER () AS total FROM (" + sql + ") x ORDER BY name LIMIT 3",
                (org.springframework.jdbc.core.RowCallbackHandler) row -> {
                    names.add(row.getString("name"));
                    total[0] = row.getInt("total");
                },
                values);
        return new Found(total[0], List.copyOf(names));
    }

    @Override
    public Found lowStock(UUID businessId, UUID branchId) {
        return found(
                businessId,
                """
                SELECT p.name FROM product p
                WHERE p.kind = 'PRODUCT' AND p.status = 'ACTIVE' AND p.minimum_stock > 0
                  AND coalesce((SELECT sum(b.quantity) FROM stock_balance b JOIN stock_location loc ON loc.id = b.location_id
                                WHERE b.product_id = p.id AND loc.branch_id = ?), 0) <= p.minimum_stock
                """,
                branchId);
    }

    @Override
    public Found expiring(UUID businessId, UUID branchId, LocalDate until) {
        return found(
                businessId,
                """
                SELECT DISTINCT p.name FROM stock_balance b
                JOIN stock_lot lot ON lot.id = b.lot_id
                JOIN stock_location loc ON loc.id = b.location_id AND loc.branch_id = ?
                JOIN product p ON p.id = b.product_id AND p.status = 'ACTIVE'
                WHERE b.quantity > 0 AND lot.expires_on IS NOT NULL AND lot.expires_on <= ?
                """,
                branchId, Date.valueOf(until));
    }

    @Override
    public Found overdueCredit(UUID businessId, Instant quietSince) {
        return found(
                businessId,
                """
                SELECT nullif(btrim(coalesce(c.legal_name, '') || coalesce(c.first_names, '') || ' ' || coalesce(c.paternal_surname, '')), '') AS name
                FROM customer c
                WHERE (SELECT coalesce(sum(CASE WHEN m.type IN ('PAYMENT', 'RETURN') THEN -m.amount_cents ELSE m.amount_cents END), 0)
                       FROM customer_credit_movement m WHERE m.customer_id = c.id) > 0
                  AND (SELECT max(m.recorded_at) FROM customer_credit_movement m WHERE m.customer_id = c.id) < ?
                """,
                Timestamp.from(quietSince));
    }

    @Override
    public Found walletPending(UUID businessId, UUID branchId) {
        return found(
                businessId,
                """
                SELECT 'CI-' || lpad(s.number::text, 8, '0') AS name FROM sale s JOIN sale_payment p ON p.sale_id = s.id
                WHERE s.branch_id = ? AND NOT p.wallet_confirmed AND NOT EXISTS (SELECT 1 FROM wallet_review w WHERE w.sale_id = s.id)
                UNION ALL
                SELECT 'Abono' AS name FROM customer_credit_movement m
                WHERE m.branch_id = ? AND NOT m.wallet_confirmed AND NOT EXISTS (SELECT 1 FROM credit_wallet_review r WHERE r.movement_id = m.id)
                """,
                branchId, branchId);
    }

    @Override
    public Found supplierDue(UUID businessId, UUID branchId, LocalDate until) {
        return found(
                businessId,
                """
                SELECT coalesce(nullif(btrim(coalesce(s.trade_name, s.legal_name, '') || coalesce(s.first_names, '') || ' ' || coalesce(s.paternal_surname, '')), ''),
                                'Compra') AS name
                FROM purchase p LEFT JOIN supplier s ON s.id = p.supplier_id
                WHERE p.branch_id = ? AND p.due_on IS NOT NULL AND p.due_on <= ?
                  AND p.total_cents > coalesce((SELECT sum(pp.amount_cents) FROM purchase_payment pp WHERE pp.purchase_id = p.id), 0)
                """,
                branchId, Date.valueOf(until));
    }

    @Override
    public Found layawayOverdue(UUID businessId, UUID branchId, LocalDate today) {
        return found(
                businessId,
                """
                SELECT l.first_names || coalesce(' ' || l.paternal_surname, '') AS name FROM layaway l
                WHERE l.branch_id = ? AND l.due_on < ? AND NOT EXISTS (SELECT 1 FROM layaway_close c WHERE c.layaway_id = l.id)
                """,
                branchId, Date.valueOf(today));
    }

    @Override
    public Found workOrderLate(UUID businessId, UUID branchId, LocalDate today) {
        return found(
                businessId,
                """
                SELECT o.item_description AS name FROM work_order o
                WHERE o.branch_id = ? AND o.promised_on < ?
                  AND NOT EXISTS (SELECT 1 FROM work_order_status s WHERE s.work_order_id = o.id AND s.status IN ('DELIVERED', 'CANCELLED'))
                """,
                branchId, Date.valueOf(today));
    }

    @Override
    public long monthMovement(UUID businessId, Instant from, Instant to, LocalDate firstDay, LocalDate lastDay) {
        var value = jdbc(businessId).queryForObject(
                """
                SELECT greatest(
                    coalesce((SELECT sum(total_cents) FROM sale WHERE sold_at >= ? AND sold_at < ?), 0),
                    coalesce((SELECT sum(total_cents) FROM purchase WHERE purchased_on BETWEEN ? AND ?), 0))
                """,
                Long.class, Timestamp.from(from), Timestamp.from(to), Date.valueOf(firstDay), Date.valueOf(lastDay));
        return value == null ? 0 : value;
    }

    @Override
    public TaxCap taxCap(UUID businessId, NrusCategory category) {
        return jdbc(businessId).queryForObject(
                "SELECT monthly_cap_cents, warn_percent FROM tax_regime_limit WHERE code = ?",
                (row, index) -> new TaxCap(row.getLong(1), row.getInt(2)),
                category.name());
    }

    @Override
    public List<UUID> branches(UUID businessId) {
        return jdbc(businessId).queryForList("SELECT id FROM branch ORDER BY is_main DESC, name", UUID.class);
    }

    @Override
    public List<UUID> owners(UUID businessId) {
        return jdbc(businessId).queryForList(
                """
                SELECT DISTINCT m.person_id FROM staff_member m
                JOIN staff_assignment a ON a.person_id = m.person_id
                JOIN role r ON r.id = a.role_id
                WHERE r.is_owner AND m.status = 'active'
                """,
                UUID.class);
    }

    @Override
    public List<Membership> businessesOf(UUID personId) {
        return tenancy.businessesOf(personId).stream()
                .filter(business -> "ACTIVE".equalsIgnoreCase(business.status()))
                .map(business -> new Membership(business.id(), business.tradeName()))
                .toList();
    }

    @Override
    public boolean markDelivered(UUID businessId, UUID personId, String alertKey, LocalDate day) {
        return jdbc(businessId).update(
                "INSERT INTO alert_delivery (person_id, alert_key, day) VALUES (?, ?, ?) ON CONFLICT DO NOTHING", personId, alertKey, Date.valueOf(day)) == 1;
    }
}
