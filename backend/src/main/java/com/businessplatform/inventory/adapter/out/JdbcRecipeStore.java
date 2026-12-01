package com.businessplatform.inventory.adapter.out;

import com.businessplatform.inventory.application.port.RecipeStore;
import com.businessplatform.inventory.domain.InventoryModels.ProductKind;
import com.businessplatform.inventory.domain.InventoryModels.StockUnit;
import com.businessplatform.inventory.domain.InventoryModels.Tracking;
import com.businessplatform.tenancy.TenancyService;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class JdbcRecipeStore implements RecipeStore {

    private final TenancyService tenancy;

    JdbcRecipeStore(TenancyService tenancy) {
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
    public boolean recipesEnabled(UUID businessId) {
        return Boolean.TRUE.equals(jdbc(businessId).queryForObject(
                "SELECT EXISTS (SELECT 1 FROM business_capability WHERE capability = 'RECIPES')", Boolean.class));
    }

    @Override
    public Optional<RecipeProduct> product(UUID businessId, UUID productId) {
        return jdbc(businessId).query(
                """
                SELECT p.id, p.name, p.kind, p.tracking, p.unit, p.status = 'ACTIVE' AS active,
                       (SELECT v.id FROM product_variant v WHERE v.product_id = p.id ORDER BY v.is_default DESC, v.position LIMIT 1) AS default_variant
                FROM product p WHERE p.id = ?
                """,
                (row, index) -> new RecipeProduct(
                        row.getObject("id", UUID.class), row.getString("name"), ProductKind.valueOf(row.getString("kind")),
                        Tracking.valueOf(row.getString("tracking")), StockUnit.valueOf(row.getString("unit")), row.getBoolean("active"),
                        row.getObject("default_variant", UUID.class)),
                productId).stream().findFirst();
    }

    @Override
    public void lockProduct(UUID businessId, UUID productId) {
        jdbc(businessId).query("SELECT id FROM product WHERE id = ? FOR UPDATE", (row, index) -> row.getObject(1), productId);
    }

    @Override
    public boolean variantOf(UUID businessId, UUID productId, UUID variantId) {
        return Boolean.TRUE.equals(jdbc(businessId).queryForObject(
                "SELECT EXISTS (SELECT 1 FROM product_variant WHERE id = ? AND product_id = ?)", Boolean.class, variantId, productId));
    }

    @Override
    public long stockOnHand(UUID businessId, UUID productId) {
        var total = jdbc(businessId).queryForObject("SELECT coalesce(sum(quantity), 0) FROM stock_balance WHERE product_id = ?", Long.class, productId);
        return total == null ? 0 : total;
    }

    @Override
    public boolean hasRecipe(UUID businessId, UUID productId) {
        return Boolean.TRUE.equals(jdbc(businessId).queryForObject(
                "SELECT EXISTS (SELECT 1 FROM recipe_line WHERE product_id = ?)", Boolean.class, productId));
    }

    @Override
    public boolean usedAsIngredient(UUID businessId, UUID productId) {
        return Boolean.TRUE.equals(jdbc(businessId).queryForObject(
                "SELECT EXISTS (SELECT 1 FROM recipe_line WHERE ingredient_id = ?)", Boolean.class, productId));
    }

    @Override
    public List<Ingredient> ingredients(UUID businessId, UUID productId) {
        return jdbc(businessId).query(
                """
                SELECT r.ingredient_id, r.variant_id, r.quantity, p.unit, p.tracking,
                       CASE WHEN (SELECT count(*) FROM product_variant other WHERE other.product_id = p.id) > 1
                            THEN p.name || ' · ' || v.name ELSE p.name END AS name,
                       (SELECT sum(b.value_cents)::numeric / nullif(sum(b.quantity), 0)
                        FROM stock_balance b WHERE b.product_id = p.id AND b.quantity > 0) AS cost_per_thousandth
                FROM recipe_line r
                JOIN product p ON p.id = r.ingredient_id
                JOIN product_variant v ON v.id = r.variant_id
                WHERE r.product_id = ?
                ORDER BY r.position
                """,
                (row, index) -> new Ingredient(
                        row.getObject("ingredient_id", UUID.class), row.getObject("variant_id", UUID.class), row.getString("name"),
                        StockUnit.valueOf(row.getString("unit")), Tracking.valueOf(row.getString("tracking")), row.getLong("quantity"),
                        row.getBigDecimal("cost_per_thousandth")),
                productId);
    }

    @Override
    public void replace(UUID businessId, UUID productId, List<Ingredient> ingredients) {
        var jdbc = jdbc(businessId);
        jdbc.update("DELETE FROM recipe_line WHERE product_id = ?", productId);
        for (var position = 0; position < ingredients.size(); position++) {
            var ingredient = ingredients.get(position);
            jdbc.update("INSERT INTO recipe_line (product_id, ingredient_id, variant_id, quantity, position) VALUES (?, ?, ?, ?, ?)",
                    productId, ingredient.ingredientId(), ingredient.variantId(), ingredient.quantity(), position);
        }
    }

    @Override
    public Taken taken(UUID businessId, UUID operationId, UUID variantId, String movementType) {
        return jdbc(businessId).queryForObject(
                """
                SELECT coalesce(-sum(quantity), 0) AS quantity, coalesce(-sum(value_cents), 0) AS value_cents
                FROM stock_movement WHERE operation_id = ? AND variant_id = ? AND type = ?
                """,
                (row, index) -> new Taken(row.getLong("quantity"), row.getLong("value_cents")),
                operationId, variantId, movementType);
    }
}
