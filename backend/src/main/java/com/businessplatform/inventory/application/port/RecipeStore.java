package com.businessplatform.inventory.application.port;

import com.businessplatform.inventory.domain.InventoryModels.ProductKind;
import com.businessplatform.inventory.domain.InventoryModels.StockUnit;
import com.businessplatform.inventory.domain.InventoryModels.Tracking;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

/** Recipes of one business: what each dish takes from stock. */
public interface RecipeStore {

    /** A product as a recipe needs to know it. */
    record RecipeProduct(UUID id, String name, ProductKind kind, Tracking tracking, StockUnit unit, boolean active, UUID defaultVariantId) {}

    /** One ingredient of a dish; {@code costPerThousandth} is its average cost on hand across the business, null without stock. */
    record Ingredient(UUID ingredientId, UUID variantId, String name, StockUnit unit, Tracking tracking, long quantity, BigDecimal costPerThousandth) {}

    /** What an operation took of one variant: quantity and value, both positive. */
    record Taken(long quantity, long valueCents) {}

    <T> T inTransaction(UUID businessId, Supplier<T> work);

    boolean recipesEnabled(UUID businessId);

    Optional<RecipeProduct> product(UUID businessId, UUID productId);

    /** Locks the dish row so two cooks do not save its recipe over each other. */
    void lockProduct(UUID businessId, UUID productId);

    boolean variantOf(UUID businessId, UUID productId, UUID variantId);

    /** Units on hand of the product across all branches, in thousandths. */
    long stockOnHand(UUID businessId, UUID productId);

    boolean hasRecipe(UUID businessId, UUID productId);

    boolean usedAsIngredient(UUID businessId, UUID productId);

    /** The dish's ingredients in the order they were written. Empty when the product has no recipe. */
    List<Ingredient> ingredients(UUID businessId, UUID productId);

    void replace(UUID businessId, UUID productId, List<Ingredient> ingredients);

    Taken taken(UUID businessId, UUID operationId, UUID variantId, String movementType);
}
