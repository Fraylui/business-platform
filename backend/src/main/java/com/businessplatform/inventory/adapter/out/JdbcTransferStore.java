package com.businessplatform.inventory.adapter.out;

import com.businessplatform.inventory.application.port.TransferStore;
import com.businessplatform.inventory.domain.TransferModels.TransferLineView;
import com.businessplatform.inventory.domain.TransferModels.TransferRow;
import com.businessplatform.inventory.domain.TransferModels.TransferStatus;
import com.businessplatform.inventory.domain.TransferModels.TransferView;
import com.businessplatform.inventory.domain.TransferRules;
import com.businessplatform.tenancy.TenancyService;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class JdbcTransferStore implements TransferStore {

    private static final String PERSON = "nullif(concat_ws(' ', %1$s.first_names, %1$s.paternal_surname), '')";

    private static final String SELECT = """
            SELECT t.*, f.name AS from_name, d.name AS to_name,
                   %s AS sent_by_name, %s AS closed_by_name,
                   (SELECT count(*) FROM stock_transfer_line l WHERE l.transfer_id = t.id) AS line_count,
                   (SELECT coalesce(sum(l.value_cents), 0) FROM stock_transfer_line l WHERE l.transfer_id = t.id) AS value_cents
            FROM stock_transfer t
            JOIN branch f ON f.id = t.from_branch_id
            JOIN branch d ON d.id = t.to_branch_id
            LEFT JOIN staff_member sender ON sender.person_id = t.sent_by
            LEFT JOIN staff_member closer ON closer.person_id = t.closed_by
            """.formatted(PERSON.formatted("sender"), PERSON.formatted("closer"));

    private final TenancyService tenancy;

    JdbcTransferStore(TenancyService tenancy) {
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
    public long nextNumber(UUID businessId) {
        var number = jdbc(businessId).queryForObject("UPDATE transfer_counter SET last_number = last_number + 1 RETURNING last_number", Long.class);
        if (number == null) {
            throw new IllegalStateException("The transfer counter is missing");
        }
        return number;
    }

    @Override
    public Optional<String> branchName(UUID businessId, UUID branchId) {
        return jdbc(businessId).queryForList("SELECT name FROM branch WHERE id = ?", String.class, branchId).stream().findFirst();
    }

    @Override
    public void insert(UUID businessId, NewTransfer transfer) {
        jdbc(businessId).update(
                "INSERT INTO stock_transfer (id, number, from_branch_id, to_branch_id, note, sent_by, send_operation_id) VALUES (?, ?, ?, ?, ?, ?, ?)",
                transfer.id(), transfer.number(), transfer.fromBranchId(), transfer.toBranchId(), transfer.note(), transfer.sentBy(), transfer.sendOperationId());
    }

    @Override
    public void insertLine(UUID businessId, UUID transferId, NewLine line) {
        var jdbc = jdbc(businessId);
        jdbc.update(
                """
                INSERT INTO stock_transfer_line (id, transfer_id, position, product_id, variant_id, presentation_id, product_name, variant_name,
                                                 presentation_name, factor, quantity, base_quantity, value_cents)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                line.id(), transferId, line.position(), line.productId(), line.variantId(), line.presentationId(), line.productName(), line.variantName(),
                line.presentationName(), line.factor(), line.quantity(), line.baseQuantity(), line.valueCents());
        for (var serialId : line.serialIds()) {
            jdbc.update("INSERT INTO stock_transfer_serial (line_id, serial_id) VALUES (?, ?)", line.id(), serialId);
        }
    }

    @Override
    public Optional<StoredTransfer> lock(UUID businessId, UUID transferId) {
        var jdbc = jdbc(businessId);
        var found = jdbc.query(
                "SELECT id, from_branch_id, to_branch_id, status FROM stock_transfer WHERE id = ? FOR UPDATE",
                (row, index) -> new Object[] {row.getObject("from_branch_id", UUID.class), row.getObject("to_branch_id", UUID.class), row.getString("status")},
                transferId);
        if (found.isEmpty()) {
            return Optional.empty();
        }
        var lines = jdbc.query(
                "SELECT id, product_id, variant_id, factor, quantity, base_quantity, value_cents FROM stock_transfer_line WHERE transfer_id = ? ORDER BY position",
                (row, index) -> new StoredLine(
                        row.getObject("id", UUID.class), row.getObject("product_id", UUID.class), row.getObject("variant_id", UUID.class), row.getLong("factor"),
                        row.getLong("quantity"), row.getLong("base_quantity"), row.getLong("value_cents"),
                        jdbc.queryForList("SELECT s.serial_id FROM stock_transfer_serial s JOIN stock_serial n ON n.id = s.serial_id WHERE s.line_id = ? ORDER BY n.serial",
                                UUID.class, row.getObject("id", UUID.class))),
                transferId);
        var row = found.getFirst();
        return Optional.of(new StoredTransfer(transferId, (UUID) row[0], (UUID) row[1], TransferStatus.valueOf((String) row[2]), lines));
    }

    @Override
    public void close(UUID businessId, UUID transferId, TransferStatus status, UUID closedBy, UUID closeOperationId) {
        jdbc(businessId).update(
                "UPDATE stock_transfer SET status = ?, closed_by = ?, closed_at = now(), close_operation_id = ? WHERE id = ? AND status = 'IN_TRANSIT'",
                status.name(), closedBy, closeOperationId, transferId);
    }

    @Override
    public void saveReceived(UUID businessId, UUID lineId, long receivedQuantity, String reason) {
        jdbc(businessId).update("UPDATE stock_transfer_line SET received_quantity = ?, reason = ? WHERE id = ?", receivedQuantity, reason, lineId);
    }

    @Override
    public void markSerial(UUID businessId, UUID lineId, UUID serialId, boolean received) {
        jdbc(businessId).update("UPDATE stock_transfer_serial SET received = ? WHERE line_id = ? AND serial_id = ?", received, lineId, serialId);
    }

    @Override
    public List<String> serialNumbers(UUID businessId, Collection<UUID> serialIds) {
        var numbers = new ArrayList<String>();
        for (var id : serialIds) {
            numbers.add(jdbc(businessId).queryForObject("SELECT serial FROM stock_serial WHERE id = ?", String.class, id));
        }
        return numbers;
    }

    @Override
    public Optional<TransferView> view(UUID businessId, UUID transferId, boolean withCost) {
        var jdbc = jdbc(businessId);
        var lines = jdbc.query(
                "SELECT * FROM stock_transfer_line WHERE transfer_id = ? ORDER BY position",
                (row, index) -> {
                    var lineId = row.getObject("id", UUID.class);
                    var received = row.getObject("received_quantity") == null ? null : row.getLong("received_quantity");
                    return new TransferLineView(
                            lineId, row.getObject("product_id", UUID.class), row.getObject("variant_id", UUID.class), row.getObject("presentation_id", UUID.class),
                            row.getString("product_name"), row.getString("variant_name"), row.getString("presentation_name"), row.getLong("quantity"), received,
                            row.getString("reason"),
                            jdbc.queryForList("SELECT n.serial FROM stock_transfer_serial s JOIN stock_serial n ON n.id = s.serial_id WHERE s.line_id = ? ORDER BY n.serial",
                                    String.class, lineId),
                            jdbc.queryForList(
                                    "SELECT n.serial FROM stock_transfer_serial s JOIN stock_serial n ON n.id = s.serial_id WHERE s.line_id = ? AND s.received = false ORDER BY n.serial",
                                    String.class, lineId));
                },
                transferId);
        return jdbc.query(SELECT + " WHERE t.id = ?", (row, index) -> {
            var number = row.getLong("number");
            return new TransferView(
                    row.getObject("id", UUID.class), number, TransferRules.code(number), row.getObject("from_branch_id", UUID.class), row.getString("from_name"),
                    row.getObject("to_branch_id", UUID.class), row.getString("to_name"), TransferStatus.valueOf(row.getString("status")), row.getString("note"),
                    row.getString("sent_by_name"), row.getTimestamp("sent_at").toInstant(), row.getString("closed_by_name"), instant(row.getTimestamp("closed_at")),
                    withCost ? Long.valueOf(row.getLong("value_cents")) : null, lines);
        }, transferId).stream().findFirst();
    }

    @Override
    public List<TransferRow> list(UUID businessId, Collection<UUID> branchIds, TransferStatus status, UUID branchId, int limit) {
        var where = new ArrayList<String>();
        var values = new ArrayList<Object>();
        if (branchIds != null) {
            where.add("(t.from_branch_id = ANY (?) OR t.to_branch_id = ANY (?))");
            var ids = branchIds.toArray(UUID[]::new);
            values.add(ids);
            values.add(ids);
        }
        if (status != null) {
            where.add("t.status = ?");
            values.add(status.name());
        }
        if (branchId != null) {
            where.add("(t.from_branch_id = ? OR t.to_branch_id = ?)");
            values.add(branchId);
            values.add(branchId);
        }
        values.add(limit);
        return jdbc(businessId).query(
                SELECT + (where.isEmpty() ? "" : " WHERE " + String.join(" AND ", where)) + " ORDER BY t.number DESC LIMIT ?",
                (row, index) -> new TransferRow(
                        row.getObject("id", UUID.class), TransferRules.code(row.getLong("number")), row.getObject("from_branch_id", UUID.class), row.getString("from_name"),
                        row.getObject("to_branch_id", UUID.class), row.getString("to_name"), TransferStatus.valueOf(row.getString("status")), row.getInt("line_count"),
                        row.getTimestamp("sent_at").toInstant(), instant(row.getTimestamp("closed_at"))),
                values.toArray());
    }

    private static java.time.Instant instant(Timestamp timestamp) {
        return timestamp == null ? null : timestamp.toInstant();
    }
}
