package com.businessplatform.inventory.domain;

import com.businessplatform.common.DomainException;
import com.businessplatform.common.DomainException.Kind;
import com.businessplatform.inventory.domain.RecipeModels.RecipeLineRequest;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.RoundingMode;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;

public final class RecipeRules {

    public static final int MAX_INGREDIENTS = 30;
    private static final long ONE = 1000;

    private RecipeRules() {}

    /** At most 30 ingredients, each with a positive quantity and named once. An empty list removes the recipe. */
    public static List<RecipeLineRequest> check(UUID productId, List<RecipeLineRequest> lines) {
        if (lines == null) {
            throw invalid("RECIPE_REQUIRED", "Indica los insumos del plato.");
        }
        if (lines.size() > MAX_INGREDIENTS) {
            throw invalid("TOO_MANY_INGREDIENTS", "Un plato puede llevar hasta %d insumos.".formatted(MAX_INGREDIENTS));
        }
        var seen = new HashSet<UUID>();
        for (var line : lines) {
            if (line == null || line.ingredientId() == null) {
                throw invalid("INGREDIENT_REQUIRED", "Elige el insumo de cada línea.");
            }
            if (line.ingredientId().equals(productId)) {
                throw invalid("RECIPE_NESTED", "Un plato no puede ser insumo de sí mismo.");
            }
            if (line.quantity() <= 0 || line.quantity() > 1_000_000_000L) {
                throw invalid("INGREDIENT_QUANTITY_INVALID", "Cada insumo necesita una cantidad mayor que cero.");
            }
            if (!seen.add(line.variantId() != null ? line.variantId() : line.ingredientId())) {
                throw invalid("INGREDIENT_REPEATED", "Cada insumo va una sola vez en la receta.");
            }
        }
        return lines;
    }

    /**
     * How much of an ingredient a sold quantity of the dish takes. Both are in thousandths of their base unit; the
     * result rounds half up, so a quarter of a chicken in each of three plates is 750, never 749.
     */
    public static long ingredientQuantity(long perDishUnit, long dishQuantity) {
        return BigInteger.valueOf(perDishUnit).multiply(BigInteger.valueOf(dishQuantity))
                .add(BigInteger.valueOf(ONE / 2)).divide(BigInteger.valueOf(ONE)).longValueExact();
    }

    /** The part of the dish that an ingredient's shortage leaves without stock, never more than what was sold. */
    public static long dishShortage(long ingredientShortage, long perDishUnit, long dishQuantity) {
        if (ingredientShortage <= 0) {
            return 0;
        }
        var dishes = BigDecimal.valueOf(ingredientShortage).multiply(BigDecimal.valueOf(ONE))
                .divide(BigDecimal.valueOf(perDishUnit), 0, RoundingMode.CEILING).longValueExact();
        return Math.min(dishes, dishQuantity);
    }

    private static DomainException invalid(String code, String message) {
        return new DomainException(Kind.INVALID, code, message);
    }
}
