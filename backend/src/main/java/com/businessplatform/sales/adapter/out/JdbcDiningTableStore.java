package com.businessplatform.sales.adapter.out;

import com.businessplatform.sales.application.port.DiningTableStore;
import com.businessplatform.sales.domain.DiningTableModels.TableStatus;
import com.businessplatform.sales.domain.DiningTableModels.TableView;
import com.businessplatform.tenancy.TenancyService;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class JdbcDiningTableStore implements DiningTableStore {

    private final TenancyService tenancy;

    JdbcDiningTableStore(TenancyService tenancy) {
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
    public boolean tableServiceEnabled(UUID businessId) {
        return Boolean.TRUE.equals(jdbc(businessId).queryForObject(
                "SELECT EXISTS (SELECT 1 FROM business_capability WHERE capability = 'TABLE_SERVICE')", Boolean.class));
    }

    @Override
    public boolean branchExists(UUID businessId, UUID branchId) {
        return Boolean.TRUE.equals(jdbc(businessId).queryForObject("SELECT EXISTS (SELECT 1 FROM branch WHERE id = ?)", Boolean.class, branchId));
    }

    @Override
    public boolean neverHadTables(UUID businessId, UUID branchId) {
        return Boolean.FALSE.equals(jdbc(businessId).queryForObject(
                "SELECT EXISTS (SELECT 1 FROM dining_table WHERE branch_id = ?)", Boolean.class, branchId));
    }

    /** A table is to be charged once the kitchen has finished everything sent to it. */
    @Override
    public List<TableView> tables(UUID businessId, UUID branchId) {
        return jdbc(businessId).query(
                """
                SELECT t.id, t.name, t.position, o.id AS order_id, o.opened_at, concat_ws(' ', st.first_names, st.paternal_surname) AS waiter_name,
                       EXISTS (SELECT 1 FROM table_order_line l WHERE l.order_id = o.id AND l.status = 'OPEN')
                       AND NOT EXISTS (SELECT 1 FROM table_order_line l WHERE l.order_id = o.id AND l.status = 'OPEN' AND l.kitchen_status = 'PENDING')
                           AS to_charge
                FROM dining_table t
                LEFT JOIN table_order o ON o.table_id = t.id AND o.status = 'OPEN'
                LEFT JOIN staff_member st ON st.person_id = o.waiter_id
                WHERE t.branch_id = ? AND t.active
                ORDER BY t.position, t.name
                """,
                (row, index) -> {
                    var orderId = row.getObject("order_id", UUID.class);
                    var status = orderId == null ? TableStatus.FREE : row.getBoolean("to_charge") ? TableStatus.TO_CHARGE : TableStatus.OPEN;
                    var opened = row.getTimestamp("opened_at");
                    return new TableView(row.getObject("id", UUID.class), row.getString("name"), row.getInt("position"), status, orderId,
                            opened == null ? null : opened.toInstant(), orderId == null ? null : row.getString("waiter_name"));
                },
                branchId);
    }

    @Override
    public void lockBranchTables(UUID businessId, UUID branchId) {
        jdbc(businessId).queryForObject("SELECT id FROM branch WHERE id = ? FOR UPDATE", UUID.class, branchId);
    }

    @Override
    public boolean activeTableOf(UUID businessId, UUID branchId, UUID tableId) {
        return Boolean.TRUE.equals(jdbc(businessId).queryForObject(
                "SELECT EXISTS (SELECT 1 FROM dining_table WHERE id = ? AND branch_id = ? AND active)", Boolean.class, tableId, branchId));
    }

    @Override
    public boolean hasOpenOrder(UUID businessId, UUID tableId) {
        return Boolean.TRUE.equals(jdbc(businessId).queryForObject(
                "SELECT EXISTS (SELECT 1 FROM table_order WHERE table_id = ? AND status = 'OPEN')", Boolean.class, tableId));
    }

    @Override
    public void deactivateAllBut(UUID businessId, UUID branchId, List<UUID> keep) {
        var jdbc = jdbc(businessId);
        var kept = keep.toArray(UUID[]::new);
        jdbc.update("UPDATE dining_table SET active = false WHERE branch_id = ? AND active AND NOT (id = ANY (?))", branchId, kept);
        // Kept tables take a passing name first, so two tables can swap names without tripping the unique index.
        jdbc.update("UPDATE dining_table SET name = 'tmp-' || left(md5(id::text), 20) WHERE id = ANY (?)", (Object) kept);
    }

    @Override
    public void update(UUID businessId, UUID tableId, String name, int position) {
        jdbc(businessId).update("UPDATE dining_table SET name = ?, position = ? WHERE id = ?", name, position, tableId);
    }

    @Override
    public void insert(UUID businessId, UUID branchId, String name, int position) {
        jdbc(businessId).update("INSERT INTO dining_table (branch_id, name, position) VALUES (?, ?, ?)", branchId, name, position);
    }
}
