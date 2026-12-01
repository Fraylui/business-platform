package com.businessplatform.inventory.application;

import com.businessplatform.common.DomainException;
import com.businessplatform.common.DomainException.Kind;
import com.businessplatform.inventory.application.port.RecipeStore;
import com.businessplatform.inventory.application.port.RecipeStore.Ingredient;
import com.businessplatform.inventory.domain.InventoryModels.ProductKind;
import com.businessplatform.inventory.domain.InventoryModels.Tracking;
import com.businessplatform.inventory.domain.RecipeModels.RecipeLineView;
import com.businessplatform.inventory.domain.RecipeModels.RecipeRequest;
import com.businessplatform.inventory.domain.RecipeModels.RecipeView;
import com.businessplatform.inventory.domain.RecipeRules;
import com.businessplatform.team.AccessContext;
import com.businessplatform.team.Permission;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
 * What each dish takes from stock. A dish keeps no stock of its own: selling it takes its ingredients, and its cost
 * is what those ingredients cost.
 */
@Service
public class RecipeUseCases {

    private final RecipeStore store;

    public RecipeUseCases(RecipeStore store) {
        this.store = store;
    }

    public RecipeView recipe(AccessContext context, UUID productId) {
        requireEnabled(context);
        if (!context.has(Permission.PRODUCT_MANAGE) && !context.has(Permission.SALES_SELL) && !context.has(Permission.COST_VIEW)) {
            throw DomainException.notFound();
        }
        var businessId = context.businessId();
        store.product(businessId, productId).orElseThrow(DomainException::notFound);
        return view(productId, store.ingredients(businessId, productId), context.has(Permission.COST_VIEW));
    }

    /** Replaces the dish's ingredients. An empty list turns the dish back into a product that keeps its own stock. */
    public RecipeView replace(AccessContext context, UUID productId, RecipeRequest request) {
        requireEnabled(context);
        var lines = RecipeRules.check(productId, request == null ? null : request.lines());
        var businessId = context.businessId();
        var ingredients = store.inTransaction(businessId, () -> {
            store.lockProduct(businessId, productId);
            var dish = store.product(businessId, productId).orElseThrow(DomainException::notFound);
            if (!lines.isEmpty()) {
                if (dish.kind() == ProductKind.SERVICE) {
                    throw unprocessable("RECIPE_ON_SERVICE", "Un servicio no lleva receta.");
                }
                if (dish.tracking() != Tracking.NONE || store.stockOnHand(businessId, productId) != 0) {
                    throw unprocessable("RECIPE_WITH_STOCK",
                            "%s tiene stock propio. Un plato con receta no guarda stock: deja su stock en cero primero.".formatted(dish.name()));
                }
                if (store.usedAsIngredient(businessId, productId)) {
                    throw unprocessable("RECIPE_NESTED", "%s es insumo de otro plato, así que no puede tener receta.".formatted(dish.name()));
                }
            }
            var chosen = new ArrayList<Ingredient>();
            for (var line : lines) {
                var ingredient = store.product(businessId, line.ingredientId())
                        .filter(found -> found.active())
                        .orElseThrow(() -> unprocessable("INGREDIENT_NOT_FOUND", "Elige insumos que sigan a la venta."));
                if (ingredient.kind() == ProductKind.SERVICE) {
                    throw unprocessable("INGREDIENT_IS_SERVICE", "%s es un servicio y no puede ser insumo.".formatted(ingredient.name()));
                }
                if (ingredient.tracking() == Tracking.SERIAL) {
                    throw unprocessable("INGREDIENT_HAS_SERIALS", "%s se controla por número de serie y no puede ser insumo.".formatted(ingredient.name()));
                }
                if (store.hasRecipe(businessId, ingredient.id())) {
                    throw unprocessable("RECIPE_NESTED", "%s ya es un plato con receta y no puede ser insumo.".formatted(ingredient.name()));
                }
                var variantId = line.variantId() != null ? line.variantId() : ingredient.defaultVariantId();
                if (variantId == null || !store.variantOf(businessId, ingredient.id(), variantId)) {
                    throw DomainException.notFound();
                }
                chosen.add(new Ingredient(ingredient.id(), variantId, ingredient.name(), ingredient.unit(), ingredient.tracking(), line.quantity(), null));
            }
            store.replace(businessId, productId, chosen);
            return store.ingredients(businessId, productId);
        });
        return view(productId, ingredients, context.has(Permission.COST_VIEW));
    }

    private static RecipeView view(UUID productId, java.util.List<Ingredient> ingredients, boolean seesCost) {
        var lines = new ArrayList<RecipeLineView>();
        long total = 0;
        var complete = seesCost;
        for (var ingredient : ingredients) {
            Long cost = null;
            if (seesCost && ingredient.costPerThousandth() != null) {
                cost = ingredient.costPerThousandth().multiply(BigDecimal.valueOf(ingredient.quantity())).setScale(0, RoundingMode.HALF_UP).longValueExact();
                total += cost;
            } else {
                complete = false;
            }
            lines.add(new RecipeLineView(ingredient.ingredientId(), ingredient.variantId(), ingredient.name(), ingredient.unit(), ingredient.quantity(), cost));
        }
        return new RecipeView(productId, lines, complete && !lines.isEmpty() ? total : null);
    }

    private void requireEnabled(AccessContext context) {
        if (!store.recipesEnabled(context.businessId())) {
            throw new DomainException(Kind.FORBIDDEN, "RECIPES_NOT_ENABLED", "Este negocio no tiene activadas las recetas.");
        }
    }

    private static DomainException unprocessable(String code, String message) {
        return new DomainException(Kind.UNPROCESSABLE, code, message);
    }
}
