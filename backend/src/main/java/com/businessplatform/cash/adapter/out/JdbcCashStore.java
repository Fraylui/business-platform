package com.businessplatform.cash.adapter.out;

import com.businessplatform.cash.SaleCash.Method;
import com.businessplatform.cash.application.port.CashStore;
import com.businessplatform.cash.domain.CashModels.CashCountView;
import com.businessplatform.cash.domain.CashModels.CashMode;
import com.businessplatform.cash.domain.CashModels.DayMovement;
import com.businessplatform.cash.domain.CashModels.ManualMovement;
import com.businessplatform.cash.domain.CashModels.MethodTotal;
import com.businessplatform.cash.domain.CashModels.RegisterView;
import com.businessplatform.cash.domain.CashModels.SessionStatus;
import com.businessplatform.tenancy.TenancyService;
import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class JdbcCashStore implements CashStore {

    private static final String SESSION_COLUMNS = """
            SELECT s.id, s.register_id, r.name AS register_name, s.branch_id, s.mode, s.status, s.opened_by, s.opened_at, s.opening_cents,
                   s.closed_at, s.expected_cents, s.counted_cents, s.difference_cents, s.closing_note,
                   opener.first_names AS opener_first, opener.paternal_surname AS opener_last,
                   closer.first_names AS closer_first, closer.paternal_surname AS closer_last
            FROM cash_session s
            JOIN cash_register r ON r.id = s.register_id
            LEFT JOIN staff_member opener ON opener.person_id = s.opened_by
            LEFT JOIN staff_member closer ON closer.person_id = s.closed_by
            """;

    private final TenancyService tenancy;

    JdbcCashStore(TenancyService tenancy) {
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
    public Optional<CashMode> lockModeForSale(UUID businessId, UUID branchId) {
        return readMode(businessId, "SELECT mode FROM branch_cash_setting WHERE branch_id = ? FOR SHARE", branchId);
    }

    @Override
    public Optional<CashMode> lockModeForChange(UUID businessId, UUID branchId) {
        return readMode(businessId, "SELECT mode FROM branch_cash_setting WHERE branch_id = ? FOR UPDATE", branchId);
    }

    @Override
    public Optional<CashMode> mode(UUID businessId, UUID branchId) {
        return readMode(businessId, "SELECT mode FROM branch_cash_setting WHERE branch_id = ?", branchId);
    }

    private Optional<CashMode> readMode(UUID businessId, String sql, UUID branchId) {
        return jdbc(businessId).queryForList(sql, String.class, branchId).stream().findFirst().map(CashMode::valueOf);
    }

    @Override
    public void changeMode(UUID businessId, UUID branchId, CashMode mode) {
        jdbc(businessId).update("UPDATE branch_cash_setting SET mode = ? WHERE branch_id = ?", mode.name(), branchId);
    }

    @Override
    public boolean hasOpenSessions(UUID businessId, UUID branchId) {
        return Boolean.TRUE.equals(jdbc(businessId).queryForObject(
                "SELECT EXISTS (SELECT 1 FROM cash_session WHERE branch_id = ? AND status = 'OPEN')", Boolean.class, branchId));
    }

    @Override
    public List<RegisterView> registers(UUID businessId, UUID branchId) {
        return jdbc(businessId).query(
                """
                SELECT r.id, r.name, r.is_default, s.id AS session_id, staff.first_names, staff.paternal_surname
                FROM cash_register r
                LEFT JOIN cash_session s ON s.register_id = r.id AND s.status = 'OPEN' AND s.mode <> 'PER_USER'
                LEFT JOIN staff_member staff ON staff.person_id = s.opened_by
                WHERE r.branch_id = ?
                ORDER BY r.is_default DESC, lower(r.name)
                """,
                (row, index) -> new RegisterView(
                        row.getObject("id", UUID.class),
                        row.getString("name"),
                        row.getBoolean("is_default"),
                        row.getObject("session_id", UUID.class),
                        fullName(row.getString("first_names"), row.getString("paternal_surname"))),
                branchId);
    }

    @Override
    public Optional<UUID> insertRegister(UUID businessId, UUID branchId, String name) {
        return jdbc(businessId)
                .queryForList("INSERT INTO cash_register (branch_id, name) VALUES (?, ?) ON CONFLICT DO NOTHING RETURNING id", UUID.class, branchId, name)
                .stream()
                .findFirst();
    }

    @Override
    public Optional<UUID> openSession(UUID businessId, UUID registerId, UUID branchId, CashMode mode, UUID openedBy, long openingCents) {
        return jdbc(businessId)
                .queryForList(
                        """
                        INSERT INTO cash_session (register_id, branch_id, mode, opened_by, opening_cents) VALUES (?, ?, ?, ?, ?)
                        ON CONFLICT DO NOTHING RETURNING id
                        """,
                        UUID.class,
                        registerId,
                        branchId,
                        mode.name(),
                        openedBy,
                        openingCents)
                .stream()
                .findFirst();
    }

    @Override
    public Optional<Session> find(UUID businessId, UUID sessionId) {
        return jdbc(businessId).query(SESSION_COLUMNS + " WHERE s.id = ?", (row, index) -> toSession(row), sessionId).stream().findFirst();
    }

    @Override
    public Optional<Session> lockForClosing(UUID businessId, UUID sessionId) {
        var jdbc = jdbc(businessId);
        var locked = jdbc.queryForList("SELECT id FROM cash_session WHERE id = ? FOR UPDATE", UUID.class, sessionId);
        return locked.isEmpty() ? Optional.empty() : find(businessId, sessionId);
    }

    @Override
    public Optional<UUID> lockCurrentForSale(UUID businessId, UUID branchId, CashMode mode, UUID personId) {
        return current(businessId, branchId, mode, personId, " FOR SHARE");
    }

    @Override
    public Optional<UUID> currentSessionId(UUID businessId, UUID branchId, CashMode mode, UUID personId) {
        return current(businessId, branchId, mode, personId, "");
    }

    /** A shared register serves everyone in the branch. Every other mode follows the person. */
    private Optional<UUID> current(UUID businessId, UUID branchId, CashMode mode, UUID personId, String lock) {
        var jdbc = jdbc(businessId);
        if (mode == CashMode.SHARED) {
            return jdbc.queryForList(
                            """
                            SELECT s.id FROM cash_session s
                            WHERE s.branch_id = ? AND s.status = 'OPEN' AND s.mode = 'SHARED'
                              AND s.register_id = (SELECT id FROM cash_register WHERE branch_id = ? AND is_default)
                            """ + lock,
                            UUID.class,
                            branchId,
                            branchId)
                    .stream()
                    .findFirst();
        }
        return jdbc.queryForList(
                        "SELECT id FROM cash_session WHERE branch_id = ? AND opened_by = ? AND status = 'OPEN' AND mode = ?" + lock,
                        UUID.class,
                        branchId,
                        personId,
                        mode.name())
                .stream()
                .findFirst();
    }

    @Override
    public void insertSaleMovement(UUID businessId, LocalDate day, UUID saleId, UUID branchId, UUID sessionId, Method method, long amountCents, UUID actorId) {
        jdbc(businessId).update(
                """
                INSERT INTO cash_movement (business_day, branch_id, session_id, type, method, amount_cents, sale_id, actor_id)
                VALUES (?, ?, ?::uuid, 'SALE', ?, ?, ?, ?)
                """,
                Date.valueOf(day),
                branchId,
                sessionId,
                method.name(),
                amountCents,
                saleId,
                actorId);
    }

    @Override
    public void insertManualMovement(
            UUID businessId, LocalDate day, UUID branchId, UUID sessionId, ManualMovement type, long amountCents, String note, UUID actorId) {
        jdbc(businessId).update(
                """
                INSERT INTO cash_movement (business_day, branch_id, session_id, type, method, amount_cents, note, actor_id)
                VALUES (?, ?, ?, ?, 'CASH', ?, ?, ?)
                """,
                Date.valueOf(day),
                branchId,
                sessionId,
                type.name(),
                amountCents,
                note,
                actorId);
    }

    @Override
    public void insertDayMovement(UUID businessId, LocalDate day, UUID branchId, DayMovement type, long amountCents, String note, UUID actorId) {
        jdbc(businessId).update(
                """
                INSERT INTO cash_movement (business_day, branch_id, type, method, amount_cents, note, actor_id)
                VALUES (?, ?, ?, 'CASH', ?, ?, ?)
                """,
                Date.valueOf(day),
                branchId,
                type.name(),
                amountCents,
                note,
                actorId);
    }

    @Override
    public List<MethodTotal> daySales(UUID businessId, UUID branchId, LocalDate day) {
        return dayTotals(businessId, branchId, day, "SALE");
    }

    @Override
    public List<MethodTotal> dayCollections(UUID businessId, UUID branchId, LocalDate day) {
        return dayTotals(businessId, branchId, day, "COLLECTION,LAYAWAY_PAYMENT");
    }

    /** {@code types} is a comma-separated list. */
    private List<MethodTotal> dayTotals(UUID businessId, UUID branchId, LocalDate day, String types) {
        return jdbc(businessId).query(
                """
                SELECT method, sum(amount_cents) AS total FROM cash_movement
                WHERE branch_id = ? AND business_day = ? AND type = ANY(string_to_array(?, ',')) AND session_id IS NULL
                GROUP BY method ORDER BY method
                """,
                (row, index) -> new MethodTotal(Method.valueOf(row.getString("method")), row.getLong("total")),
                branchId,
                Date.valueOf(day),
                types);
    }

    @Override
    public long daySupplierPayments(UUID businessId, UUID branchId, LocalDate day) {
        var total = jdbc(businessId).queryForObject(
                "SELECT coalesce(sum(amount_cents), 0) FROM cash_movement WHERE branch_id = ? AND business_day = ? AND type = 'SUPPLIER_PAYMENT' AND session_id IS NULL",
                Long.class,
                branchId,
                Date.valueOf(day));
        return total == null ? 0 : total;
    }

    @Override
    public long dayRefunds(UUID businessId, UUID branchId, LocalDate day) {
        var total = jdbc(businessId).queryForObject(
                """
                SELECT coalesce(sum(amount_cents), 0) FROM cash_movement
                WHERE branch_id = ? AND business_day = ? AND type IN ('REFUND', 'LAYAWAY_REFUND') AND method = 'CASH' AND session_id IS NULL
                """,
                Long.class,
                branchId,
                Date.valueOf(day));
        return total == null ? 0 : total;
    }

    @Override
    public long sessionRefunds(UUID businessId, UUID sessionId) {
        var total = jdbc(businessId).queryForObject(
                "SELECT coalesce(sum(amount_cents), 0) FROM cash_movement WHERE session_id = ? AND type IN ('REFUND', 'LAYAWAY_REFUND') AND method = 'CASH'", Long.class, sessionId);
        return total == null ? 0 : total;
    }

    @Override
    public void insertRefundMovement(UUID businessId, LocalDate day, UUID returnId, UUID branchId, UUID sessionId, Method method, long amountCents, UUID actorId) {
        jdbc(businessId).update(
                """
                INSERT INTO cash_movement (business_day, branch_id, session_id, type, method, amount_cents, sale_return_id, actor_id)
                VALUES (?, ?, ?::uuid, 'REFUND', ?, ?, ?, ?)
                """,
                Date.valueOf(day),
                branchId,
                sessionId,
                method.name(),
                amountCents,
                returnId,
                actorId);
    }

    @Override
    public void insertLayawayPaymentMovement(UUID businessId, LocalDate day, UUID paymentId, UUID branchId, UUID sessionId, Method method, long amountCents, UUID actorId) {
        jdbc(businessId).update(
                """
                INSERT INTO cash_movement (business_day, branch_id, session_id, type, method, amount_cents, layaway_payment_id, actor_id)
                VALUES (?, ?, ?::uuid, 'LAYAWAY_PAYMENT', ?, ?, ?, ?)
                """,
                Date.valueOf(day), branchId, sessionId, method.name(), amountCents, paymentId, actorId);
    }

    @Override
    public void insertLayawayRefundMovement(UUID businessId, LocalDate day, UUID layawayId, UUID branchId, UUID sessionId, Method method, long amountCents, UUID actorId) {
        jdbc(businessId).update(
                """
                INSERT INTO cash_movement (business_day, branch_id, session_id, type, method, amount_cents, layaway_id, actor_id)
                VALUES (?, ?, ?::uuid, 'LAYAWAY_REFUND', ?, ?, ?, ?)
                """,
                Date.valueOf(day), branchId, sessionId, method.name(), amountCents, layawayId, actorId);
    }

    @Override
    public long dayCommissionPayments(UUID businessId, UUID branchId, LocalDate day) {
        var total = jdbc(businessId).queryForObject(
                "SELECT coalesce(sum(amount_cents), 0) FROM cash_movement WHERE branch_id = ? AND business_day = ? AND type = 'COMMISSION_PAYMENT' AND session_id IS NULL",
                Long.class,
                branchId,
                Date.valueOf(day));
        return total == null ? 0 : total;
    }

    @Override
    public long sessionCommissionPayments(UUID businessId, UUID sessionId) {
        var total = jdbc(businessId).queryForObject(
                "SELECT coalesce(sum(amount_cents), 0) FROM cash_movement WHERE session_id = ? AND type = 'COMMISSION_PAYMENT'", Long.class, sessionId);
        return total == null ? 0 : total;
    }

    @Override
    public void insertCommissionPaymentMovement(
            UUID businessId, LocalDate day, UUID commissionPaymentId, UUID branchId, UUID sessionId, long amountCents, UUID actorId) {
        jdbc(businessId).update(
                """
                INSERT INTO cash_movement (business_day, branch_id, session_id, type, method, amount_cents, commission_payment_id, actor_id)
                VALUES (?, ?, ?::uuid, 'COMMISSION_PAYMENT', 'CASH', ?, ?, ?)
                """,
                Date.valueOf(day), branchId, sessionId, amountCents, commissionPaymentId, actorId);
    }

    @Override
    public long sessionSupplierPayments(UUID businessId, UUID sessionId) {
        var total = jdbc(businessId).queryForObject(
                "SELECT coalesce(sum(amount_cents), 0) FROM cash_movement WHERE session_id = ? AND type = 'SUPPLIER_PAYMENT'", Long.class, sessionId);
        return total == null ? 0 : total;
    }

    @Override
    public void insertSupplierPaymentMovement(
            UUID businessId, LocalDate day, UUID purchasePaymentId, UUID branchId, UUID sessionId, long amountCents, UUID actorId) {
        jdbc(businessId).update(
                """
                INSERT INTO cash_movement (business_day, branch_id, session_id, type, method, amount_cents, purchase_payment_id, actor_id)
                VALUES (?, ?, ?::uuid, 'SUPPLIER_PAYMENT', 'CASH', ?, ?, ?)
                """,
                Date.valueOf(day),
                branchId,
                sessionId,
                amountCents,
                purchasePaymentId,
                actorId);
    }

    @Override
    public void insertCollectionMovement(
            UUID businessId, LocalDate day, UUID creditMovementId, UUID branchId, UUID sessionId, Method method, long amountCents, UUID actorId) {
        jdbc(businessId).update(
                """
                INSERT INTO cash_movement (business_day, branch_id, session_id, type, method, amount_cents, credit_movement_id, actor_id)
                VALUES (?, ?, ?::uuid, 'COLLECTION', ?, ?, ?, ?)
                """,
                Date.valueOf(day),
                branchId,
                sessionId,
                method.name(),
                amountCents,
                creditMovementId,
                actorId);
    }

    @Override
    public long dayTotal(UUID businessId, UUID branchId, LocalDate day, DayMovement type) {
        var total = jdbc(businessId).queryForObject(
                "SELECT coalesce(sum(amount_cents), 0) FROM cash_movement WHERE branch_id = ? AND business_day = ? AND type = ?",
                Long.class,
                branchId,
                Date.valueOf(day),
                type.name());
        return total == null ? 0 : total;
    }

    @Override
    public void insertCount(UUID businessId, LocalDate day, UUID branchId, long expectedCents, long countedCents, String note, UUID countedBy) {
        jdbc(businessId).update(
                """
                INSERT INTO cash_count (business_day, branch_id, expected_cents, counted_cents, difference_cents, note, counted_by)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """,
                Date.valueOf(day),
                branchId,
                expectedCents,
                countedCents,
                countedCents - expectedCents,
                note,
                countedBy);
    }

    @Override
    public Optional<CashCountView> lastCount(UUID businessId, UUID branchId, LocalDate day) {
        return jdbc(businessId)
                .query(
                        """
                        SELECT c.id, c.counted_at, c.expected_cents, c.counted_cents, c.difference_cents, c.note, staff.first_names, staff.paternal_surname
                        FROM cash_count c
                        LEFT JOIN staff_member staff ON staff.person_id = c.counted_by
                        WHERE c.branch_id = ? AND c.business_day = ?
                        ORDER BY c.id DESC
                        LIMIT 1
                        """,
                        (row, index) -> new CashCountView(
                                row.getObject("id", UUID.class),
                                row.getTimestamp("counted_at").toInstant(),
                                fullName(row.getString("first_names"), row.getString("paternal_surname")),
                                row.getLong("expected_cents"),
                                row.getLong("counted_cents"),
                                row.getLong("difference_cents"),
                                row.getString("note")),
                        branchId,
                        Date.valueOf(day))
                .stream()
                .findFirst();
    }

    @Override
    public List<MethodTotal> salesByMethod(UUID businessId, UUID sessionId) {
        return sessionTotals(businessId, sessionId, "SALE");
    }

    @Override
    public List<MethodTotal> collectionsByMethod(UUID businessId, UUID sessionId) {
        return sessionTotals(businessId, sessionId, "COLLECTION,LAYAWAY_PAYMENT");
    }

    private List<MethodTotal> sessionTotals(UUID businessId, UUID sessionId, String types) {
        return jdbc(businessId).query(
                """
                SELECT method, sum(amount_cents) AS total FROM cash_movement
                WHERE session_id = ? AND type = ANY(string_to_array(?, ','))
                GROUP BY method ORDER BY method
                """,
                (row, index) -> new MethodTotal(Method.valueOf(row.getString("method")), row.getLong("total")),
                sessionId,
                types);
    }

    @Override
    public long manualTotal(UUID businessId, UUID sessionId, ManualMovement type) {
        var total = jdbc(businessId).queryForObject(
                "SELECT coalesce(sum(amount_cents), 0) FROM cash_movement WHERE session_id = ? AND type = ?", Long.class, sessionId, type.name());
        return total == null ? 0 : total;
    }

    @Override
    public void close(UUID businessId, Closing closing) {
        jdbc(businessId).update(
                """
                UPDATE cash_session
                SET status = 'CLOSED', closed_by = ?, closed_at = now(), expected_cents = ?, counted_cents = ?, difference_cents = ?, closing_note = ?
                WHERE id = ?
                """,
                closing.closedBy(),
                closing.expectedCents(),
                closing.countedCents(),
                closing.countedCents() - closing.expectedCents(),
                closing.note(),
                closing.sessionId());
    }

    private static Session toSession(ResultSet row) throws SQLException {
        return new Session(
                row.getObject("id", UUID.class),
                row.getObject("register_id", UUID.class),
                row.getString("register_name"),
                row.getObject("branch_id", UUID.class),
                CashMode.valueOf(row.getString("mode")),
                SessionStatus.valueOf(row.getString("status")),
                row.getObject("opened_by", UUID.class),
                fullName(row.getString("opener_first"), row.getString("opener_last")),
                row.getTimestamp("opened_at").toInstant(),
                row.getLong("opening_cents"),
                instant(row.getTimestamp("closed_at")),
                fullName(row.getString("closer_first"), row.getString("closer_last")),
                row.getObject("expected_cents", Long.class),
                row.getObject("counted_cents", Long.class),
                row.getObject("difference_cents", Long.class),
                row.getString("closing_note"));
    }

    private static Instant instant(Timestamp timestamp) {
        return timestamp == null ? null : timestamp.toInstant();
    }

    private static String fullName(String firstNames, String surname) {
        return firstNames == null ? null : firstNames + " " + surname;
    }
}
