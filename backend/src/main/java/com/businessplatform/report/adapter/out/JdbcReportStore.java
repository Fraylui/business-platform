package com.businessplatform.report.adapter.out;

import com.businessplatform.report.application.port.ReportStore;
import com.businessplatform.report.domain.ReportModels.ReportIdleProduct;
import com.businessplatform.report.domain.ReportModels.ReportMethodAmount;
import com.businessplatform.report.domain.ReportModels.ReportPersonAmount;
import com.businessplatform.report.domain.ReportModels.ReportProductAmount;
import com.businessplatform.report.domain.ReportModels.ReportSaleRow;
import com.businessplatform.tenancy.TenancyService;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class JdbcReportStore implements ReportStore {

    /** The same filter the sales screen uses, so both always agree. */
    private static final String SALES = "s.branch_id = ? AND s.sold_at >= ? AND s.sold_at < ? AND (?::uuid IS NULL OR s.sold_by = ?::uuid)";

    private static final String SELLER = "nullif(concat_ws(' ', staff.first_names, staff.paternal_surname), '')";

    private final TenancyService tenancy;

    JdbcReportStore(TenancyService tenancy) {
        this.tenancy = tenancy;
    }

    private JdbcTemplate jdbc(UUID businessId) {
        return tenancy.open(businessId).jdbc();
    }

    private static Object[] values(UUID branchId, Instant from, Instant to, UUID soldBy, Object... extra) {
        var values = new ArrayList<Object>(List.of(branchId, Timestamp.from(from), Timestamp.from(to)));
        values.add(soldBy);
        values.add(soldBy);
        values.addAll(Arrays.asList(extra));
        return values.toArray();
    }

    private static Object[] repeated(int times, UUID branchId, Instant from, Instant to, UUID soldBy) {
        var all = new ArrayList<Object>();
        for (var index = 0; index < times; index++) {
            all.addAll(Arrays.asList(values(branchId, from, to, soldBy)));
        }
        return all.toArray();
    }

    @Override
    public boolean branchExists(UUID businessId, UUID branchId) {
        return Boolean.TRUE.equals(jdbc(businessId).queryForObject("SELECT EXISTS (SELECT 1 FROM branch WHERE id = ?)", Boolean.class, branchId));
    }

    /** Profit leaves out miscellaneous items, whose cost is unknown, and takes back what returns gave back. */
    @Override
    public Totals totals(UUID businessId, UUID branchId, Instant from, Instant to, UUID soldBy) {
        return jdbc(businessId).queryForObject(
                """
                SELECT (SELECT count(*) FROM sale s WHERE %1$s) AS sales,
                       coalesce((SELECT sum(s.total_cents) FROM sale s WHERE %1$s), 0) AS total_cents,
                       coalesce((SELECT sum(r.total_cents) FROM sale_return r JOIN sale s ON s.id = r.sale_id WHERE %1$s), 0) AS returns_cents,
                       coalesce((SELECT sum(l.total_cents - l.cost_cents) FROM sale_line l JOIN sale s ON s.id = l.sale_id
                                 WHERE l.product_id IS NOT NULL AND %1$s), 0)
                     - coalesce((SELECT sum(rl.amount_cents - round(l.cost_cents::numeric * rl.quantity / l.quantity))
                                 FROM sale_return_line rl JOIN sale_line l ON l.id = rl.sale_line_id JOIN sale s ON s.id = l.sale_id
                                 WHERE l.product_id IS NOT NULL AND %1$s), 0) AS profit_cents
                """.formatted(SALES),
                (row, index) -> new Totals(row.getLong("sales"), row.getLong("total_cents"), row.getLong("returns_cents"), row.getLong("profit_cents")),
                repeated(5, branchId, from, to, soldBy));
    }

    @Override
    public List<ReportMethodAmount> byMethod(UUID businessId, UUID branchId, Instant from, Instant to, UUID soldBy) {
        return jdbc(businessId).query(
                """
                SELECT p.method, sum(p.amount_cents) AS amount_cents
                FROM sale s JOIN sale_payment p ON p.sale_id = s.id
                WHERE %s
                GROUP BY p.method ORDER BY amount_cents DESC, p.method
                """.formatted(SALES),
                (row, index) -> new ReportMethodAmount(row.getString("method"), row.getLong("amount_cents")),
                values(branchId, from, to, soldBy));
    }

    @Override
    public List<Sold> sales(UUID businessId, UUID branchId, Instant from, Instant to, UUID soldBy) {
        return jdbc(businessId).query(
                "SELECT s.sold_at, s.total_cents FROM sale s WHERE %s".formatted(SALES),
                (row, index) -> new Sold(row.getTimestamp("sold_at").toInstant(), row.getLong("total_cents")),
                values(branchId, from, to, soldBy));
    }

    @Override
    public List<ReportProductAmount> topProducts(UUID businessId, UUID branchId, Instant from, Instant to, UUID soldBy, int limit) {
        return jdbc(businessId).query(
                """
                SELECT l.product_id, p.name, p.unit, sum(l.base_quantity) AS quantity, sum(l.total_cents) AS amount_cents,
                       sum(l.total_cents - l.cost_cents) AS profit_cents
                FROM sale_line l JOIN sale s ON s.id = l.sale_id JOIN product p ON p.id = l.product_id
                WHERE %s
                GROUP BY l.product_id, p.name, p.unit
                ORDER BY amount_cents DESC, quantity DESC, p.name
                LIMIT ?
                """.formatted(SALES),
                (row, index) -> new ReportProductAmount(
                        row.getObject("product_id", UUID.class), row.getString("name"), row.getString("unit"), row.getLong("quantity"),
                        row.getLong("amount_cents"), row.getLong("profit_cents")),
                values(branchId, from, to, soldBy, limit));
    }

    @Override
    public List<ReportPersonAmount> people(UUID businessId, UUID branchId, Instant from, Instant to, UUID soldBy) {
        return jdbc(businessId).query(
                """
                SELECT s.sold_by, %s AS name, count(*) AS sales, sum(s.total_cents) AS total_cents
                FROM sale s LEFT JOIN staff_member staff ON staff.person_id = s.sold_by
                WHERE %s
                GROUP BY s.sold_by, name
                ORDER BY total_cents DESC, name
                """.formatted(SELLER, SALES),
                (row, index) -> new ReportPersonAmount(row.getObject("sold_by", UUID.class), row.getString("name"), row.getLong("sales"), row.getLong("total_cents")),
                values(branchId, from, to, soldBy));
    }

    @Override
    public List<ReportIdleProduct> idleProducts(UUID businessId, UUID branchId, Instant since) {
        return jdbc(businessId).query(
                """
                SELECT * FROM (
                    SELECT p.id, p.name, p.unit, sum(b.quantity) AS stock, sum(b.value_cents) AS value_cents,
                           (SELECT max(s.sold_at) FROM sale_line l JOIN sale s ON s.id = l.sale_id WHERE l.product_id = p.id AND s.branch_id = ?) AS last_sold_at
                    FROM product p
                    JOIN stock_balance b ON b.product_id = p.id
                    JOIN stock_location loc ON loc.id = b.location_id AND loc.branch_id = ?
                    WHERE p.kind = 'PRODUCT' AND p.status = 'ACTIVE'
                    GROUP BY p.id, p.name, p.unit) x
                WHERE stock > 0 AND (last_sold_at IS NULL OR last_sold_at < ?)
                ORDER BY value_cents DESC, name
                LIMIT 200
                """,
                (row, index) -> {
                    var last = row.getTimestamp("last_sold_at");
                    return new ReportIdleProduct(
                            row.getObject("id", UUID.class), row.getString("name"), row.getString("unit"), row.getLong("stock"), row.getLong("value_cents"),
                            last == null ? null : last.toInstant());
                },
                branchId, branchId, Timestamp.from(since));
    }

    @Override
    public List<ReportSaleRow> saleRows(UUID businessId, UUID branchId, Instant from, Instant to, UUID soldBy) {
        return jdbc(businessId).query(
                """
                SELECT s.sold_at, s.number, %s AS seller, p.method, s.total_cents
                FROM sale s JOIN sale_payment p ON p.sale_id = s.id LEFT JOIN staff_member staff ON staff.person_id = s.sold_by
                WHERE %s
                ORDER BY s.sold_at
                LIMIT 50000
                """.formatted(SELLER, SALES),
                (row, index) -> new ReportSaleRow(
                        row.getTimestamp("sold_at").toInstant(), "CI-%08d".formatted(row.getLong("number")), row.getString("seller"), row.getString("method"),
                        row.getLong("total_cents")),
                values(branchId, from, to, soldBy));
    }
}
