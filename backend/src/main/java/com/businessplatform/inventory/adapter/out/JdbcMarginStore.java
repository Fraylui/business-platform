package com.businessplatform.inventory.adapter.out;

import com.businessplatform.inventory.application.port.MarginStore;
import com.businessplatform.tenancy.TenancyService;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class JdbcMarginStore implements MarginStore {

    private final TenancyService tenancy;

    JdbcMarginStore(TenancyService tenancy) {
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
     * A presentation's cost is the average cost of the stock on hand times how many base units it holds; a dish's, the
     * cost of its ingredients.
     */
    @Override
    public List<PricedCost> pricedCosts(UUID businessId, UUID branchId) {
        return jdbc(businessId).query(
                """
                WITH goods AS (
                    SELECT b.product_id, sum(b.value_cents)::numeric / sum(b.quantity) AS per_thousandth
                    FROM stock_balance b JOIN stock_location loc ON loc.id = b.location_id AND loc.branch_id = ?
                    WHERE b.quantity > 0
                    GROUP BY b.product_id
                    HAVING sum(b.value_cents) > 0),
                -- A dish costs what its ingredients cost here, and only when every one of them can be valued.
                dish AS (
                    SELECT r.product_id, sum(r.quantity * g.per_thousandth) / 1000 AS per_thousandth
                    FROM recipe_line r LEFT JOIN goods g ON g.product_id = r.ingredient_id
                    GROUP BY r.product_id
                    HAVING count(g.product_id) = count(*)),
                cost AS (SELECT * FROM goods UNION ALL SELECT * FROM dish)
                SELECT p.id AS product_id, pr.id AS presentation_id,
                       CASE WHEN (SELECT count(*) FROM product_presentation other WHERE other.product_id = p.id) > 1
                            THEN p.name || ' · ' || pr.name ELSE p.name END AS item_name,
                       pr.price_cents, round(c.per_thousandth * pr.factor)::bigint AS cost_cents
                FROM product p
                JOIN product_presentation pr ON pr.product_id = p.id
                JOIN cost c ON c.product_id = p.id
                WHERE p.kind = 'PRODUCT' AND p.status = 'ACTIVE' AND pr.price_cents > 0
                """,
                (row, index) -> new PricedCost(
                        row.getObject("product_id", UUID.class),
                        row.getObject("presentation_id", UUID.class),
                        row.getString("item_name"),
                        row.getLong("price_cents"),
                        row.getLong("cost_cents")),
                branchId);
    }
}
