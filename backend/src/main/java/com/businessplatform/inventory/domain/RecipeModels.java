package com.businessplatform.inventory.domain;

import java.util.List;
import java.util.UUID;

/** A dish and the ingredients one base unit of it takes. Quantities are in thousandths of each ingredient's base unit. */
public final class RecipeModels {

    private RecipeModels() {}

    /** Without {@code variantId} the ingredient's default variant is used. */
    public record RecipeLineRequest(UUID ingredientId, UUID variantId, long quantity) {}

    public record RecipeRequest(List<RecipeLineRequest> lines) {}

    /** {@code costCents} is null for whoever does not see costs, or while the ingredient has no stock to value it by. */
    public record RecipeLineView(UUID ingredientId, UUID variantId, String name, InventoryModels.StockUnit unit, long quantity, Long costCents) {}

    /** {@code costCents} is the cost of one base unit of the dish; null when it is hidden or some ingredient cannot be valued. */
    public record RecipeView(UUID productId, List<RecipeLineView> lines, Long costCents) {}
}
