package com.businessplatform.inventory.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.businessplatform.common.DomainException;
import com.businessplatform.inventory.domain.RecipeModels.RecipeLineRequest;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;

class RecipeRulesTests {

    private static final UUID DISH = UUID.randomUUID();
    private static final UUID RICE = UUID.randomUUID();
    private static final UUID CHICKEN = UUID.randomUUID();

    private static void fails(ThrowingCallable call, String code) {
        assertThatThrownBy(call).isInstanceOfSatisfying(DomainException.class, error -> assertThat(error.code()).isEqualTo(code));
    }

    @Test
    void aRecipeNamesEachIngredientOnceWithAPositiveQuantity() {
        var leg = UUID.randomUUID();
        var breast = UUID.randomUUID();
        var ok = List.of(new RecipeLineRequest(RICE, null, 150), new RecipeLineRequest(CHICKEN, leg, 250), new RecipeLineRequest(CHICKEN, breast, 250));

        assertThat(RecipeRules.check(DISH, ok)).isEqualTo(ok);
        assertThat(RecipeRules.check(DISH, List.of())).isEmpty();
        fails(() -> RecipeRules.check(DISH, null), "RECIPE_REQUIRED");
        fails(() -> RecipeRules.check(DISH, Collections.nCopies(31, new RecipeLineRequest(RICE, null, 1))), "TOO_MANY_INGREDIENTS");
        fails(() -> RecipeRules.check(DISH, Collections.singletonList(null)), "INGREDIENT_REQUIRED");
        fails(() -> RecipeRules.check(DISH, List.of(new RecipeLineRequest(null, null, 1))), "INGREDIENT_REQUIRED");
        fails(() -> RecipeRules.check(DISH, List.of(new RecipeLineRequest(DISH, null, 1))), "RECIPE_NESTED");
        fails(() -> RecipeRules.check(DISH, List.of(new RecipeLineRequest(RICE, null, 0))), "INGREDIENT_QUANTITY_INVALID");
        fails(() -> RecipeRules.check(DISH, List.of(new RecipeLineRequest(RICE, null, 1_000_000_001L))), "INGREDIENT_QUANTITY_INVALID");
        fails(() -> RecipeRules.check(DISH, List.of(new RecipeLineRequest(RICE, null, 1), new RecipeLineRequest(RICE, null, 2))), "INGREDIENT_REPEATED");
        fails(() -> RecipeRules.check(DISH, List.of(new RecipeLineRequest(CHICKEN, leg, 1), new RecipeLineRequest(CHICKEN, leg, 2))), "INGREDIENT_REPEATED");
    }

    @Test
    void ingredientUseRoundsHalfUpAndShortageNeverPassesWhatWasSold() {
        assertThat(RecipeRules.ingredientQuantity(250, 3000)).isEqualTo(750);
        assertThat(RecipeRules.ingredientQuantity(333, 1500)).isEqualTo(500);

        assertThat(RecipeRules.dishShortage(0, 250, 3000)).isZero();
        assertThat(RecipeRules.dishShortage(-5, 250, 3000)).isZero();
        assertThat(RecipeRules.dishShortage(250, 250, 3000)).isEqualTo(1000);
        assertThat(RecipeRules.dishShortage(100, 250, 3000)).isEqualTo(400);
        assertThat(RecipeRules.dishShortage(5000, 250, 3000)).isEqualTo(3000);
    }
}
