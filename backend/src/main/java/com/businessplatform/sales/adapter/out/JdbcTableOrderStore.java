package com.businessplatform.sales.adapter.out;

import com.businessplatform.common.DomainException;
import com.businessplatform.common.DomainException.Kind;
import com.businessplatform.sales.application.port.TableOrderStore;
import com.businessplatform.sales.domain.SaleRules;
import com.businessplatform.sales.domain.TableOrderModels.KitchenLine;
import com.businessplatform.sales.domain.TableOrderModels.KitchenRound;
import com.businessplatform.sales.domain.TableOrderModels.KitchenStatus;
import com.businessplatform.sales.domain.TableOrderModels.LineStatus;
import com.businessplatform.sales.domain.TableOrderModels.OrderLineView;
import com.businessplatform.sales.domain.TableOrderModels.OrderStatus;
import com.businessplatform.sales.domain.TableOrderModels.OrderView;
import com.businessplatform.sales.domain.TableOrderRules;
import com.businessplatform.tenancy.TenancyService;
import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class JdbcTableOrderStore implements TableOrderStore {

    private static final String ORDER = """
            SELECT o.*, t.name AS table_name, concat_ws(' ', st.first_names, st.paternal_surname) AS waiter_name
            FROM table_order o
            LEFT JOIN dining_table t ON t.id = o.table_id
            LEFT JOIN staff_member st ON st.person_id = o.waiter_id
            """;

    private final TenancyService tenancy;

    JdbcTableOrderStore(TenancyService tenancy) {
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
    public Set<String> foodAbilities(UUID businessId) {
        return new HashSet<>(jdbc(businessId).queryForList(
                "SELECT capability FROM business_capability WHERE capability IN ('TABLE_SERVICE', 'TAKEAWAY_ORDERS', 'KITCHEN_SCREEN', 'KITCHEN_TICKET')",
                String.class));
    }

    @Override
    public boolean branchExists(UUID businessId, UUID branchId) {
        return Boolean.TRUE.equals(jdbc(businessId).queryForObject("SELECT EXISTS (SELECT 1 FROM branch WHERE id = ?)", Boolean.class, branchId));
    }

    @Override
    public boolean activeTableOf(UUID businessId, UUID branchId, UUID tableId) {
        return Boolean.TRUE.equals(jdbc(businessId).queryForObject(
                "SELECT EXISTS (SELECT 1 FROM dining_table WHERE id = ? AND branch_id = ? AND active)", Boolean.class, tableId, branchId));
    }

    @Override
    public long nextNumber(UUID businessId) {
        return jdbc(businessId).queryForObject("UPDATE table_order_counter SET last_number = last_number + 1 RETURNING last_number", Long.class);
    }

    @Override
    public int nextTakeawayNumber(UUID businessId, UUID branchId, LocalDate day) {
        return jdbc(businessId).queryForObject(
                """
                INSERT INTO takeaway_counter (branch_id, day, last_number) VALUES (?, ?, 1)
                ON CONFLICT (branch_id, day) DO UPDATE SET last_number = takeaway_counter.last_number + 1
                RETURNING last_number
                """,
                Integer.class, branchId, Date.valueOf(day));
    }

    @Override
    public UUID insertOrder(UUID businessId, NewOrder order) {
        try {
            return jdbc(businessId).queryForObject(
                    """
                    INSERT INTO table_order (number, branch_id, table_id, takeaway_number, customer_name, waiter_id)
                    VALUES (?, ?, ?, ?, ?, ?) RETURNING id
                    """,
                    UUID.class, order.number(), order.branchId(), order.tableId(), order.takeawayNumber(), order.customerName(), order.waiterId());
        } catch (DuplicateKeyException exception) {
            throw tableTaken();
        }
    }

    @Override
    public Optional<LockedOrder> lockOrder(UUID businessId, UUID orderId) {
        return jdbc(businessId).query(
                """
                SELECT o.id, o.branch_id, o.table_id, o.status, o.rounds, o.waiter_id,
                       (SELECT count(*) FROM table_order_line l WHERE l.order_id = o.id) AS lines
                FROM table_order o WHERE o.id = ? FOR UPDATE OF o
                """,
                (row, index) -> new LockedOrder(
                        row.getObject("id", UUID.class), row.getObject("branch_id", UUID.class), row.getObject("table_id", UUID.class),
                        OrderStatus.valueOf(row.getString("status")), row.getInt("rounds"), row.getInt("lines"), row.getObject("waiter_id", UUID.class)),
                orderId).stream().findFirst();
    }

    @Override
    public UUID insertLine(UUID businessId, NewLine line) {
        return jdbc(businessId).queryForObject(
                """
                INSERT INTO table_order_line (order_id, round, product_id, variant_id, presentation_id, item_name, factor, quantity, base_quantity,
                                              unit_price_cents, note, added_by, parent_line_id, takes_stock)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) RETURNING id
                """,
                UUID.class, line.orderId(), line.round(), line.productId(), line.variantId(), line.presentationId(), line.itemName(), line.factor(),
                line.quantity(), line.baseQuantity(), line.unitPriceCents(), line.note(), line.addedBy(), line.parentLineId(), line.takesStock());
    }

    @Override
    public void markStockTaken(UUID businessId, UUID lineId, long costCents) {
        jdbc(businessId).update("UPDATE table_order_line SET stock_taken = true, stock_cost_cents = ? WHERE id = ?", costCents, lineId);
    }

    @Override
    public void setRounds(UUID businessId, UUID orderId, int rounds) {
        jdbc(businessId).update("UPDATE table_order SET rounds = ? WHERE id = ?", rounds, orderId);
    }

    @Override
    public void moveTo(UUID businessId, UUID orderId, UUID tableId) {
        try {
            jdbc(businessId).update("UPDATE table_order SET table_id = ? WHERE id = ?", tableId, orderId);
        } catch (DuplicateKeyException exception) {
            throw tableTaken();
        }
    }

    @Override
    public Optional<OrderView> order(UUID businessId, UUID orderId) {
        return views(businessId, ORDER + " WHERE o.id = ?", orderId).stream().findFirst();
    }

    @Override
    public List<OrderView> openOrders(UUID businessId, UUID branchId) {
        return views(businessId, ORDER + " WHERE o.branch_id = ? AND o.status = 'OPEN' ORDER BY o.opened_at", branchId);
    }

    private List<OrderView> views(UUID businessId, String sql, Object... arguments) {
        var jdbc = jdbc(businessId);
        var orders = new LinkedHashMap<UUID, ResultHolder>();
        jdbc.query(sql, row -> {
            orders.put(row.getObject("id", UUID.class), new ResultHolder(row));
        }, arguments);
        if (orders.isEmpty()) {
            return List.of();
        }
        var ids = orders.keySet().toArray(UUID[]::new);
        var linesByOrder = new LinkedHashMap<UUID, List<OrderLineView>>();
        jdbc.query("SELECT * FROM table_order_line WHERE order_id = ANY (?) ORDER BY round, added_at, id", row -> {
            linesByOrder.computeIfAbsent(row.getObject("order_id", UUID.class), key -> new ArrayList<>()).add(lineView(row));
        }, (Object) ids);
        return orders.values().stream().map(holder -> holder.view(linesByOrder.getOrDefault(holder.id, List.of()))).toList();
    }

    /** The order's own columns, read while the row is current, joined with its lines afterwards. */
    private static final class ResultHolder {
        private final UUID id;
        private final long number;
        private final UUID branchId;
        private final UUID tableId;
        private final String tableName;
        private final Integer takeawayNumber;
        private final String customerName;
        private final UUID waiterId;
        private final String waiterName;
        private final OrderStatus status;
        private final int rounds;
        private final Instant openedAt;
        private final Instant closedAt;

        ResultHolder(ResultSet row) throws SQLException {
            id = row.getObject("id", UUID.class);
            number = row.getLong("number");
            branchId = row.getObject("branch_id", UUID.class);
            tableId = row.getObject("table_id", UUID.class);
            tableName = row.getString("table_name");
            takeawayNumber = row.getObject("takeaway_number", Integer.class);
            customerName = row.getString("customer_name");
            waiterId = row.getObject("waiter_id", UUID.class);
            waiterName = row.getString("waiter_name");
            status = OrderStatus.valueOf(row.getString("status"));
            rounds = row.getInt("rounds");
            openedAt = instant(row.getTimestamp("opened_at"));
            closedAt = instant(row.getTimestamp("closed_at"));
        }

        OrderView view(List<OrderLineView> lines) {
            var open = lines.stream().filter(line -> line.status() == LineStatus.OPEN).mapToLong(OrderLineView::totalCents).sum();
            return new OrderView(id, TableOrderRules.code(number), branchId, tableId, tableName, takeawayNumber, customerName, waiterId, waiterName, status,
                    rounds, openedAt, closedAt, open, List.copyOf(lines));
        }
    }

    private static Instant instant(Timestamp timestamp) {
        return timestamp == null ? null : timestamp.toInstant();
    }

    private static OrderLineView lineView(ResultSet row) throws SQLException {
        var quantity = row.getLong("quantity");
        var price = row.getLong("unit_price_cents");
        return new OrderLineView(
                row.getObject("id", UUID.class), row.getInt("round"), row.getObject("product_id", UUID.class), row.getObject("variant_id", UUID.class),
                row.getObject("presentation_id", UUID.class), row.getString("item_name"), quantity, price, SaleRules.lineTotal(price, quantity),
                row.getString("note"), LineStatus.valueOf(row.getString("status")), KitchenStatus.valueOf(row.getString("kitchen_status")),
                row.getBoolean("stock_taken"), row.getObject("sale_id", UUID.class), row.getString("void_reason"),
                row.getObject("parent_line_id", UUID.class));
    }

    @Override
    public Optional<StoredLine> line(UUID businessId, UUID orderId, UUID lineId) {
        return jdbc(businessId).query("SELECT * FROM table_order_line WHERE id = ? AND order_id = ?", (row, index) -> storedLine(row), lineId, orderId)
                .stream().findFirst();
    }

    @Override
    public List<StoredLine> lines(UUID businessId, UUID orderId) {
        return jdbc(businessId).query("SELECT * FROM table_order_line WHERE order_id = ? ORDER BY round, added_at, id", (row, index) -> storedLine(row), orderId);
    }

    private static StoredLine storedLine(ResultSet row) throws SQLException {
        return new StoredLine(
                row.getObject("id", UUID.class), row.getObject("order_id", UUID.class), row.getInt("round"), row.getObject("product_id", UUID.class),
                row.getObject("variant_id", UUID.class), row.getObject("presentation_id", UUID.class), row.getLong("quantity"), row.getLong("base_quantity"),
                row.getLong("unit_price_cents"), LineStatus.valueOf(row.getString("status")), KitchenStatus.valueOf(row.getString("kitchen_status")),
                row.getBoolean("stock_taken"), row.getLong("stock_cost_cents"), row.getObject("parent_line_id", UUID.class), row.getBoolean("takes_stock"));
    }

    @Override
    public int voidLine(UUID businessId, UUID lineId, String reason, boolean cooked, UUID actorId) {
        return jdbc(businessId).update(
                "UPDATE table_order_line SET status = 'VOID', void_reason = ?, cooked = ?, voided_by = ?, voided_at = now() WHERE id = ? AND status = 'OPEN'",
                reason, cooked, actorId, lineId);
    }

    @Override
    public int markRoundReady(UUID businessId, UUID orderId, int round) {
        return jdbc(businessId).update(
                "UPDATE table_order_line SET kitchen_status = 'READY' WHERE order_id = ? AND round = ? AND kitchen_status = 'PENDING'", orderId, round);
    }

    @Override
    public List<KitchenRound> kitchen(UUID businessId, UUID branchId) {
        var rounds = new LinkedHashMap<String, KitchenRound>();
        jdbc(businessId).query(
                """
                SELECT o.id AS order_id, o.number, t.name AS table_name, o.takeaway_number, o.customer_name,
                       concat_ws(' ', st.first_names, st.paternal_surname) AS waiter_name,
                       l.id, l.round, l.item_name, l.quantity, l.note, min(l.added_at) OVER (PARTITION BY l.order_id, l.round) AS sent_at
                FROM table_order_line l
                JOIN table_order o ON o.id = l.order_id
                LEFT JOIN dining_table t ON t.id = o.table_id
                LEFT JOIN staff_member st ON st.person_id = o.waiter_id
                WHERE o.branch_id = ? AND o.status <> 'VOID' AND l.kitchen_status = 'PENDING' AND l.status <> 'VOID'
                ORDER BY sent_at, o.number, l.round, l.added_at, l.id
                """,
                row -> {
                    var orderId = row.getObject("order_id", UUID.class);
                    var round = row.getInt("round");
                    var key = orderId + "/" + round;
                    var kitchenRound = rounds.computeIfAbsent(key, ignored -> {
                        try {
                            return new KitchenRound(orderId, TableOrderRules.code(row.getLong("number")), row.getString("table_name"),
                                    row.getObject("takeaway_number", Integer.class), row.getString("customer_name"), row.getString("waiter_name"), round,
                                    instant(row.getTimestamp("sent_at")), new ArrayList<>());
                        } catch (SQLException exception) {
                            throw new IllegalStateException(exception);
                        }
                    });
                    kitchenRound.lines().add(new KitchenLine(row.getObject("id", UUID.class), row.getString("item_name"), row.getLong("quantity"),
                            row.getString("note")));
                },
                branchId);
        return rounds.values().stream()
                .map(round -> new KitchenRound(round.orderId(), round.orderCode(), round.tableName(), round.takeawayNumber(), round.customerName(),
                        round.waiterName(), round.round(), round.sentAt(), List.copyOf(round.lines())))
                .toList();
    }

    @Override
    public int charge(UUID businessId, List<UUID> lineIds, UUID saleId) {
        return jdbc(businessId).update("UPDATE table_order_line SET status = 'CHARGED', sale_id = ? WHERE id = ANY (?) AND status = 'OPEN'",
                saleId, lineIds.toArray(UUID[]::new));
    }

    @Override
    public int voidChildren(UUID businessId, UUID parentLineId, String reason, boolean cooked, UUID actorId) {
        return jdbc(businessId).update(
                """
                UPDATE table_order_line SET status = 'VOID', void_reason = ?, cooked = ?, voided_by = ?, voided_at = now()
                WHERE parent_line_id = ? AND status = 'OPEN'
                """,
                reason, cooked, actorId, parentLineId);
    }

    @Override
    public boolean cancelEmpty(UUID businessId, UUID orderId) {
        return jdbc(businessId).update(
                """
                UPDATE table_order o SET status = 'VOID', closed_at = now()
                WHERE o.id = ? AND o.status = 'OPEN'
                  AND NOT EXISTS (SELECT 1 FROM table_order_line l WHERE l.order_id = o.id AND l.status <> 'VOID')
                """,
                orderId) == 1;
    }

    @Override
    public void closeIfDone(UUID businessId, UUID orderId) {
        jdbc(businessId).update(
                """
                UPDATE table_order o
                SET status = CASE WHEN EXISTS (SELECT 1 FROM table_order_line l WHERE l.order_id = o.id AND l.status = 'CHARGED') THEN 'CLOSED' ELSE 'VOID' END,
                    closed_at = now()
                WHERE o.id = ? AND o.status = 'OPEN'
                  AND EXISTS (SELECT 1 FROM table_order_line l WHERE l.order_id = o.id)
                  AND NOT EXISTS (SELECT 1 FROM table_order_line l WHERE l.order_id = o.id AND l.status = 'OPEN')
                """,
                orderId);
    }

    @Override
    public int openOrdersCount(UUID businessId, UUID branchId) {
        var count = jdbc(businessId).queryForObject("SELECT count(*) FROM table_order WHERE branch_id = ? AND status = 'OPEN'", Integer.class, branchId);
        return count == null ? 0 : count;
    }

    private static DomainException tableTaken() {
        return new DomainException(Kind.CONFLICT, "TABLE_TAKEN", "Esa mesa ya tiene una cuenta abierta.");
    }
}
