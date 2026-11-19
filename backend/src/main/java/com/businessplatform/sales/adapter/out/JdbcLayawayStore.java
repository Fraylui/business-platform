package com.businessplatform.sales.adapter.out;

import com.businessplatform.sales.application.port.LayawayStore;
import com.businessplatform.sales.domain.LayawayModels.LayawayLineView;
import com.businessplatform.sales.domain.LayawayModels.LayawayPaymentView;
import com.businessplatform.sales.domain.LayawayModels.LayawayRow;
import com.businessplatform.sales.domain.LayawayModels.LayawayStatus;
import com.businessplatform.sales.domain.LayawayModels.LayawayView;
import com.businessplatform.sales.domain.SaleModels.PaymentMethod;
import com.businessplatform.sales.domain.SaleRules;
import com.businessplatform.tenancy.TenancyService;
import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.stereotype.Repository;

@Repository
class JdbcLayawayStore implements LayawayStore {

    /** Paid so far and how it ended, read the same way everywhere. */
    private static final String SUMMARY = """
            l.*, coalesce((SELECT sum(p.amount_cents) FROM layaway_payment p WHERE p.layaway_id = l.id), 0) AS paid_cents,
            c.kind AS close_kind, c.sale_id, c.reason, c.refund_cents, c.refund_method, c.recorded_at AS closed_at, c.recorded_by AS closed_by
            """;

    private final TenancyService tenancy;

    JdbcLayawayStore(TenancyService tenancy) {
        this.tenancy = tenancy;
    }

    private JdbcTemplate jdbc(UUID businessId) {
        return tenancy.open(businessId).jdbc();
    }

    @Override
    public long nextNumber(UUID businessId) {
        var number = jdbc(businessId).queryForObject("UPDATE layaway_counter SET last_number = last_number + 1 RETURNING last_number", Long.class);
        if (number == null) {
            throw new IllegalStateException("The layaway counter is missing");
        }
        return number;
    }

    @Override
    public void insert(UUID businessId, NewLayaway layaway, List<HeldLine> lines) {
        var jdbc = jdbc(businessId);
        jdbc.update(
                """
                INSERT INTO layaway (id, number, branch_id, first_names, paternal_surname, maternal_surname, total_cents, due_on, created_by)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                layaway.id(), layaway.number(), layaway.branchId(), layaway.firstNames(), layaway.paternalSurname(), layaway.maternalSurname(),
                layaway.totalCents(), Date.valueOf(layaway.dueOn()), layaway.createdBy());
        for (var position = 0; position < lines.size(); position++) {
            var held = lines.get(position);
            var line = held.line();
            jdbc.update(
                    """
                    INSERT INTO layaway_line (id, layaway_id, position, product_id, variant_id, presentation_id, product_name, variant_name, presentation_name,
                                              factor, quantity, base_quantity, unit_price_cents, total_cents, cost_cents)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """,
                    line.id(), layaway.id(), position, line.productId(), line.variantId(), held.presentationId(), line.productName(), line.variantName(),
                    line.presentationName(), line.factor(), line.quantity(), line.baseQuantity(), line.unitPriceCents(), line.totalCents(), line.costCents());
            for (var serial : line.serials()) {
                jdbc.update("INSERT INTO layaway_line_serial (layaway_line_id, serial) VALUES (?, ?)", line.id(), serial);
            }
        }
    }

    @Override
    public void insertPayment(UUID businessId, UUID paymentId, UUID layawayId, PaymentMethod method, long amountCents, UUID recordedBy) {
        jdbc(businessId).update(
                "INSERT INTO layaway_payment (id, layaway_id, method, amount_cents, recorded_by) VALUES (?, ?, ?, ?, ?)",
                paymentId, layawayId, method.name(), amountCents, recordedBy);
    }

    @Override
    public void insertClose(UUID businessId, Close close) {
        jdbc(businessId).update(
                """
                INSERT INTO layaway_close (layaway_id, kind, sale_id, reason, refund_cents, refund_method, recorded_by)
                VALUES (?, ?, ?::uuid, ?, ?, ?, ?)
                """,
                close.layawayId(), close.kind().name(), close.saleId(), close.reason(), close.refundCents(),
                close.refundMethod() == null ? null : close.refundMethod().name(), close.recordedBy());
    }

    @Override
    public Optional<Locked> lock(UUID businessId, UUID layawayId) {
        var jdbc = jdbc(businessId);
        if (jdbc.queryForList("SELECT id FROM layaway WHERE id = ? FOR UPDATE", UUID.class, layawayId).isEmpty()) {
            return Optional.empty();
        }
        return jdbc.query(
                        "SELECT " + SUMMARY + " FROM layaway l LEFT JOIN layaway_close c ON c.layaway_id = l.id WHERE l.id = ?",
                        (row, index) -> new Locked(
                                row.getObject("id", UUID.class), row.getObject("branch_id", UUID.class), row.getObject("created_by", UUID.class),
                                row.getLong("total_cents"), row.getLong("paid_cents"), row.getString("close_kind") != null),
                        layawayId)
                .stream()
                .findFirst();
    }

    @Override
    public List<Held> held(UUID businessId, UUID layawayId) {
        var jdbc = jdbc(businessId);
        var serials = serialsOf(jdbc, layawayId);
        return jdbc.query(
                """
                SELECT id, product_id, variant_id, presentation_id, quantity, base_quantity, unit_price_cents, cost_cents
                FROM layaway_line WHERE layaway_id = ? ORDER BY position
                """,
                (row, index) -> new Held(
                        row.getObject("product_id", UUID.class), row.getObject("variant_id", UUID.class), row.getObject("presentation_id", UUID.class),
                        row.getLong("quantity"), row.getLong("base_quantity"), row.getLong("unit_price_cents"), row.getLong("cost_cents"),
                        serials.getOrDefault(row.getObject("id", UUID.class), List.of())),
                layawayId);
    }

    @Override
    public Optional<LayawayView> find(UUID businessId, UUID layawayId, LocalDate today) {
        var jdbc = jdbc(businessId);
        var serials = serialsOf(jdbc, layawayId);
        var lines = jdbc.query(
                """
                SELECT id, product_name, variant_name, presentation_name, quantity, unit_price_cents, total_cents
                FROM layaway_line WHERE layaway_id = ? ORDER BY position
                """,
                (row, index) -> {
                    var id = row.getObject("id", UUID.class);
                    return new LayawayLineView(
                            id, row.getString("product_name"), row.getString("variant_name"), row.getString("presentation_name"), row.getLong("quantity"),
                            row.getLong("unit_price_cents"), row.getLong("total_cents"), serials.getOrDefault(id, List.of()));
                },
                layawayId);
        var payments = jdbc.query(
                """
                SELECT p.id, p.method, p.amount_cents, p.recorded_at, staff.first_names, staff.paternal_surname
                FROM layaway_payment p LEFT JOIN staff_member staff ON staff.person_id = p.recorded_by
                WHERE p.layaway_id = ? ORDER BY p.recorded_at, p.id
                """,
                (row, index) -> new LayawayPaymentView(
                        row.getObject("id", UUID.class), PaymentMethod.valueOf(row.getString("method")), row.getLong("amount_cents"),
                        row.getTimestamp("recorded_at").toInstant(), joined(row.getString("first_names"), row.getString("paternal_surname"), null)),
                layawayId);
        return jdbc.query(
                        """
                        SELECT %s, s.number AS sale_number,
                               creator.first_names AS creator_first, creator.paternal_surname AS creator_surname,
                               closer.first_names AS closer_first, closer.paternal_surname AS closer_surname
                        FROM layaway l
                        LEFT JOIN layaway_close c ON c.layaway_id = l.id
                        LEFT JOIN sale s ON s.id = c.sale_id
                        LEFT JOIN staff_member creator ON creator.person_id = l.created_by
                        LEFT JOIN staff_member closer ON closer.person_id = c.recorded_by
                        WHERE l.id = ?
                        """.formatted(SUMMARY),
                        (row, index) -> {
                            var total = row.getLong("total_cents");
                            var paid = row.getLong("paid_cents");
                            var status = statusOf(row);
                            var dueOn = row.getDate("due_on").toLocalDate();
                            var closedAt = row.getTimestamp("closed_at");
                            var refundMethod = row.getString("refund_method");
                            var saleNumber = row.getObject("sale_number", Long.class);
                            return new LayawayView(
                                    row.getObject("id", UUID.class),
                                    code(row.getLong("number")),
                                    row.getObject("branch_id", UUID.class),
                                    customerName(row),
                                    total,
                                    paid,
                                    total - paid,
                                    dueOn,
                                    status,
                                    status == LayawayStatus.OPEN && dueOn.isBefore(today),
                                    row.getTimestamp("created_at").toInstant(),
                                    joined(row.getString("creator_first"), row.getString("creator_surname"), null),
                                    lines,
                                    payments,
                                    closedAt == null ? null : closedAt.toInstant(),
                                    joined(row.getString("closer_first"), row.getString("closer_surname"), null),
                                    row.getString("reason"),
                                    row.getLong("refund_cents"),
                                    refundMethod == null ? null : PaymentMethod.valueOf(refundMethod),
                                    row.getObject("sale_id", UUID.class),
                                    saleNumber == null ? null : SaleRules.code(saleNumber));
                        },
                        layawayId)
                .stream()
                .findFirst();
    }

    @Override
    public List<LayawayRow> branchLayaways(UUID businessId, UUID branchId, LocalDate today) {
        return jdbc(businessId).query(
                """
                SELECT %s,
                       (SELECT x.product_name FROM layaway_line x WHERE x.layaway_id = l.id ORDER BY x.position LIMIT 1) AS first_product_name,
                       (SELECT count(*) FROM layaway_line x WHERE x.layaway_id = l.id) AS line_count
                FROM layaway l LEFT JOIN layaway_close c ON c.layaway_id = l.id
                WHERE l.branch_id = ?
                ORDER BY (c.kind IS NULL) DESC,
                         CASE WHEN c.kind IS NULL THEN l.due_on END ASC,
                         l.created_at DESC
                LIMIT 300
                """.formatted(SUMMARY),
                (row, index) -> {
                    var status = statusOf(row);
                    var dueOn = row.getDate("due_on").toLocalDate();
                    return new LayawayRow(
                            row.getObject("id", UUID.class), code(row.getLong("number")), customerName(row), row.getLong("total_cents"), row.getLong("paid_cents"),
                            dueOn, status, status == LayawayStatus.OPEN && dueOn.isBefore(today), row.getTimestamp("created_at").toInstant(),
                            row.getString("first_product_name"), row.getInt("line_count"));
                },
                branchId);
    }

    /** Read in one query before the lines, never a query inside another. */
    private static HashMap<UUID, List<String>> serialsOf(JdbcTemplate jdbc, UUID layawayId) {
        var serials = new HashMap<UUID, List<String>>();
        jdbc.query(
                """
                SELECT s.layaway_line_id, s.serial FROM layaway_line_serial s JOIN layaway_line l ON l.id = s.layaway_line_id
                WHERE l.layaway_id = ? ORDER BY s.serial
                """,
                (RowCallbackHandler) row -> serials.computeIfAbsent(row.getObject("layaway_line_id", UUID.class), key -> new ArrayList<>())
                        .add(row.getString("serial")),
                layawayId);
        return serials;
    }

    private static LayawayStatus statusOf(ResultSet row) throws SQLException {
        var kind = row.getString("close_kind");
        return kind == null ? LayawayStatus.OPEN : LayawayStatus.valueOf(kind);
    }

    private static String code(long number) {
        return "SP-%08d".formatted(number);
    }

    private static String customerName(ResultSet row) throws SQLException {
        return joined(row.getString("first_names"), row.getString("paternal_surname"), row.getString("maternal_surname"));
    }

    /** A name is built only to show it, from its separate parts. */
    private static String joined(String first, String second, String third) {
        var name = Stream.of(first, second, third).filter(part -> part != null && !part.isBlank()).collect(Collectors.joining(" "));
        return name.isEmpty() ? null : name;
    }
}
