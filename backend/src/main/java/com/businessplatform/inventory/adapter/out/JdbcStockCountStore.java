package com.businessplatform.inventory.adapter.out;

import com.businessplatform.inventory.application.port.StockCountStore;
import com.businessplatform.inventory.domain.StockCountModels.CountPending;
import com.businessplatform.inventory.domain.StockCountModels.CountStatus;
import com.businessplatform.tenancy.TenancyService;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class JdbcStockCountStore implements StockCountStore {

    private static final String PERSON = "nullif(concat_ws(' ', staff.first_names, staff.paternal_surname), '')";

    /** A variant's name as people say it: the product, plus the variant when the product has more than one. */
    private static final String ITEM_NAME = """
            CASE WHEN (SELECT count(*) FROM product_variant other WHERE other.product_id = p.id) > 1
                 THEN p.name || ' · ' || v.name ELSE p.name END""";

    private static final String HEADER = """
            SELECT c.id, c.branch_id, c.name, c.status, c.started_at, %s AS started_by
            FROM stock_count c LEFT JOIN staff_member staff ON staff.person_id = c.started_by
            """.formatted(PERSON);

    private final TenancyService tenancy;

    JdbcStockCountStore(TenancyService tenancy) {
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
    public boolean branchExists(UUID businessId, UUID branchId) {
        return Boolean.TRUE.equals(jdbc(businessId).queryForObject("SELECT EXISTS (SELECT 1 FROM branch WHERE id = ?)", Boolean.class, branchId));
    }

    @Override
    public Optional<UUID> start(UUID businessId, UUID branchId, String name, UUID personId) {
        try {
            return Optional.ofNullable(jdbc(businessId).queryForObject(
                    "INSERT INTO stock_count (branch_id, name, started_by) VALUES (?, ?, ?) RETURNING id", UUID.class, branchId, name, personId));
        } catch (DuplicateKeyException alreadyOpen) {
            return Optional.empty();
        }
    }

    @Override
    public Optional<Header> open(UUID businessId, UUID branchId) {
        return jdbc(businessId).query(HEADER + " WHERE c.branch_id = ? AND c.status = 'OPEN'", JdbcStockCountStore::header, branchId).stream().findFirst();
    }

    @Override
    public Optional<Header> find(UUID businessId, UUID countId) {
        return jdbc(businessId).query(HEADER + " WHERE c.id = ?", JdbcStockCountStore::header, countId).stream().findFirst();
    }

    @Override
    public Optional<Header> lock(UUID businessId, UUID countId) {
        var locked = jdbc(businessId).queryForList("SELECT id FROM stock_count WHERE id = ? FOR UPDATE", UUID.class, countId);
        return locked.isEmpty() ? Optional.empty() : find(businessId, countId);
    }

    @Override
    public Optional<Countable> countable(UUID businessId, UUID productId) {
        var variants = jdbc(businessId).queryForList(
                """
                SELECT v.id FROM product p JOIN product_variant v ON v.product_id = p.id
                WHERE p.id = ? AND p.kind = 'PRODUCT' AND p.status = 'ACTIVE' AND p.tracking = 'NONE'
                ORDER BY v.position, v.name
                """,
                UUID.class, productId);
        return variants.isEmpty() ? Optional.empty() : Optional.of(new Countable(productId, variants));
    }

    @Override
    public long stockOf(UUID businessId, UUID variantId, UUID branchId) {
        var stock = jdbc(businessId).queryForObject(
                """
                SELECT coalesce(sum(b.quantity), 0) FROM stock_balance b JOIN stock_location loc ON loc.id = b.location_id AND loc.is_default
                WHERE b.variant_id = ? AND loc.branch_id = ?
                """,
                Long.class, variantId, branchId);
        return stock == null ? 0 : stock;
    }

    @Override
    public void saveLine(UUID businessId, UUID countId, UUID productId, UUID variantId, long counted, long expected, UUID personId) {
        jdbc(businessId).update(
                """
                INSERT INTO stock_count_line (count_id, variant_id, product_id, counted, expected, counted_by) VALUES (?, ?, ?, ?, ?, ?)
                ON CONFLICT (count_id, variant_id) DO UPDATE
                    SET counted = excluded.counted, expected = excluded.expected, counted_by = excluded.counted_by, counted_at = now()
                """,
                countId, variantId, productId, counted, expected, personId);
    }

    @Override
    public List<Row> lines(UUID businessId, UUID countId, UUID branchId) {
        return jdbc(businessId).query(
                """
                SELECT l.product_id, l.variant_id, %s AS item_name, p.unit, l.counted, l.expected, l.counted_at, %s AS counted_by,
                       coalesce(now_stock.quantity, 0) AS stock_now, coalesce(now_stock.value_cents, 0) AS value_now
                FROM stock_count_line l
                JOIN product p ON p.id = l.product_id
                JOIN product_variant v ON v.id = l.variant_id
                LEFT JOIN staff_member staff ON staff.person_id = l.counted_by
                LEFT JOIN LATERAL (
                    SELECT sum(b.quantity) AS quantity, sum(b.value_cents) AS value_cents
                    FROM stock_balance b JOIN stock_location loc ON loc.id = b.location_id AND loc.branch_id = ? AND loc.is_default
                    WHERE b.variant_id = l.variant_id) now_stock ON true
                WHERE l.count_id = ?
                ORDER BY l.product_id, l.variant_id
                """.formatted(ITEM_NAME, PERSON),
                (row, index) -> new Row(
                        row.getObject("product_id", UUID.class),
                        row.getObject("variant_id", UUID.class),
                        row.getString("item_name"),
                        row.getString("unit"),
                        row.getLong("counted"),
                        row.getLong("expected"),
                        row.getLong("stock_now"),
                        row.getLong("value_now"),
                        row.getString("counted_by"),
                        row.getTimestamp("counted_at").toInstant()),
                branchId, countId);
    }

    private static final String PENDING = """
            FROM product p JOIN product_variant v ON v.product_id = p.id
            WHERE p.kind = 'PRODUCT' AND p.status = 'ACTIVE' AND p.tracking = 'NONE'
              AND NOT EXISTS (SELECT 1 FROM stock_count_line l WHERE l.count_id = ? AND l.variant_id = v.id)
            """;

    @Override
    public List<CountPending> pending(UUID businessId, UUID countId, List<String> words, int limit) {
        var filter = new StringBuilder();
        var values = new ArrayList<Object>();
        values.add(countId);
        for (var word : words) {
            filter.append(" AND (p.search_text || ' ' || lower(v.name)) LIKE ? ESCAPE '\\'");
            values.add("%" + word.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%");
        }
        values.add(limit);
        return jdbc(businessId).query(
                "SELECT p.id, v.id AS variant_id, %s AS item_name, p.unit %s %s ORDER BY item_name LIMIT ?".formatted(ITEM_NAME, PENDING, filter),
                (row, index) -> new CountPending(row.getObject("id", UUID.class), row.getObject("variant_id", UUID.class), row.getString("item_name"), row.getString("unit")),
                values.toArray());
    }

    @Override
    public long pendingTotal(UUID businessId, UUID countId) {
        var total = jdbc(businessId).queryForObject("SELECT count(*) " + PENDING, Long.class, countId);
        return total == null ? 0 : total;
    }

    @Override
    public void close(UUID businessId, UUID countId, CountStatus status, UUID personId, UUID operationId) {
        jdbc(businessId).update(
                "UPDATE stock_count SET status = ?, closed_by = ?, closed_at = now(), operation_id = ?::uuid WHERE id = ? AND status = 'OPEN'",
                status.name(), personId, operationId, countId);
    }

    private static Header header(ResultSet row, int index) throws SQLException {
        return new Header(
                row.getObject("id", UUID.class),
                row.getObject("branch_id", UUID.class),
                row.getString("name"),
                CountStatus.valueOf(row.getString("status")),
                row.getTimestamp("started_at").toInstant(),
                row.getString("started_by"));
    }
}
