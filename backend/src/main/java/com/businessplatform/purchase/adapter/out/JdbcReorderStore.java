package com.businessplatform.purchase.adapter.out;

import com.businessplatform.purchase.application.port.ReorderStore;
import com.businessplatform.tenancy.TenancyService;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class JdbcReorderStore implements ReorderStore {

    private final TenancyService tenancy;

    JdbcReorderStore(TenancyService tenancy) {
        this.tenancy = tenancy;
    }

    private JdbcTemplate jdbc(UUID businessId) {
        return tenancy.open(businessId).jdbc();
    }

    @Override
    public boolean branchExists(UUID businessId, UUID branchId) {
        return Boolean.TRUE.equals(jdbc(businessId).queryForObject("SELECT EXISTS (SELECT 1 FROM branch WHERE id = ?)", Boolean.class, branchId));
    }

    /**
     * A product's minimum applies to its only variant; products with several variants (sizes, colors) are judged by what
     * each variant sells. The last purchase at the branch gives the supplier, the pack size and the cost per unit.
     */
    @Override
    public List<Candidate> candidates(UUID businessId, UUID branchId, Instant since) {
        return jdbc(businessId).query(
                """
                WITH sold AS (
                    SELECT l.variant_id, sum(l.base_quantity - coalesce(returned.quantity, 0)) AS quantity
                    FROM sale_line l JOIN sale s ON s.id = l.sale_id
                    LEFT JOIN (SELECT rl.sale_line_id, sum(rl.base_quantity) AS quantity FROM sale_return_line rl GROUP BY rl.sale_line_id) returned
                        ON returned.sale_line_id = l.id
                    WHERE s.branch_id = ? AND s.sold_at >= ? AND l.product_id IS NOT NULL
                    GROUP BY l.variant_id),
                stock AS (
                    SELECT b.variant_id, sum(b.quantity) AS quantity
                    FROM stock_balance b JOIN stock_location loc ON loc.id = b.location_id AND loc.branch_id = ?
                    GROUP BY b.variant_id),
                last_purchase AS (
                    SELECT DISTINCT ON (pl.variant_id) pl.variant_id, pu.supplier_id, pl.presentation_name,
                           round(pl.base_quantity * 1000.0 / pl.quantity)::bigint AS factor,
                           round(pl.cost_cents * 1000.0 / pl.base_quantity)::bigint AS unit_cost_cents
                    FROM purchase_line pl JOIN purchase pu ON pu.id = pl.purchase_id
                    WHERE pu.branch_id = ?
                    ORDER BY pl.variant_id, pu.purchased_on DESC, pu.recorded_at DESC)
                SELECT p.id AS product_id, v.id AS variant_id,
                       CASE WHEN count(*) OVER (PARTITION BY p.id) > 1 THEN p.name || ' · ' || v.name ELSE p.name END AS item_name,
                       p.unit, coalesce(st.quantity, 0) AS stock,
                       CASE WHEN (SELECT count(*) FROM product_variant other WHERE other.product_id = p.id) = 1 THEN p.minimum_stock ELSE 0 END AS minimum,
                       coalesce(so.quantity, 0) AS sold,
                       lp.supplier_id,
                       coalesce(sup.trade_name, sup.legal_name, nullif(concat_ws(' ', sup.first_names, sup.paternal_surname), '')) AS supplier_name,
                       sup.phone AS supplier_phone, lp.presentation_name, lp.factor, lp.unit_cost_cents
                FROM product p
                JOIN product_variant v ON v.product_id = p.id
                LEFT JOIN sold so ON so.variant_id = v.id
                LEFT JOIN stock st ON st.variant_id = v.id
                LEFT JOIN last_purchase lp ON lp.variant_id = v.id
                LEFT JOIN supplier sup ON sup.id = lp.supplier_id
                WHERE p.kind = 'PRODUCT' AND p.status = 'ACTIVE' AND (coalesce(so.quantity, 0) > 0 OR p.minimum_stock > 0)
                ORDER BY item_name
                LIMIT 2000
                """,
                (row, index) -> new Candidate(
                        row.getObject("product_id", UUID.class),
                        row.getObject("variant_id", UUID.class),
                        row.getString("item_name"),
                        row.getString("unit"),
                        row.getLong("stock"),
                        row.getLong("minimum"),
                        row.getLong("sold"),
                        row.getObject("supplier_id", UUID.class),
                        row.getString("supplier_name"),
                        row.getString("supplier_phone"),
                        row.getString("presentation_name"),
                        row.getLong("factor"),
                        row.getObject("unit_cost_cents", Long.class)),
                branchId, Timestamp.from(since), branchId, branchId);
    }
}
