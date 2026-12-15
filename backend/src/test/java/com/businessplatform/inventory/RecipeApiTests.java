package com.businessplatform.inventory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.businessplatform.PlatformIntegrationTest;
import com.businessplatform.common.DomainException;
import com.businessplatform.inventory.domain.RecipeModels.RecipeLineRequest;
import com.businessplatform.inventory.domain.RecipeRules;
import com.businessplatform.tenancy.TenancyService;
import com.jayway.jsonpath.JsonPath;
import java.util.Collections;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;

class RecipeApiTests extends PlatformIntegrationTest {

    @Autowired
    private TenancyService tenancy;

    /** A chicken shop: a whole chicken at S/ 20.00, potatoes at S/ 3.00 the kilo, and a quarter chicken plate at S/ 10.00. */
    private record Shop(Owner owner, String chicken, String potatoes, String quarter, String quarterPresentation) {}

    private Shop shop() throws Exception {
        var owner = registerBusiness();
        tenancy.open(owner.businessId()).jdbc().update("INSERT INTO business_capability (capability) VALUES ('RECIPES') ON CONFLICT DO NOTHING");
        var chicken = product(owner, "Pollo entero", "UNIT", 2_500);
        stock(owner, chicken, 10_000, 20_000);
        var potatoes = product(owner, "Papa amarilla", "KILOGRAM", 400);
        stock(owner, potatoes, 20_000, 6_000);
        var quarter = product(owner, "1/4 de pollo", "UNIT", 1_000);
        var presentation = JsonPath.<String>read(detail(owner, quarter).andReturn().getResponse().getContentAsString(), "$.presentations[0].id");
        return new Shop(owner, chicken, potatoes, quarter, presentation);
    }

    private ResultActions saveRecipe(Shop shop, String lines) throws Exception {
        return mvc.perform(signed(put("/api/v1/businesses/{id}/products/{p}/recipe", shop.owner().businessId(), shop.quarter()), shop.owner().session())
                .content("{\"lines\":[%s]}".formatted(lines)));
    }

    private String quarterRecipe(Shop shop) {
        return "{\"ingredientId\":\"%s\",\"quantity\":250},{\"ingredientId\":\"%s\",\"quantity\":150}".formatted(shop.chicken(), shop.potatoes());
    }

    @Test
    void dishCostIsSumOfIngredients() throws Exception {
        var shop = shop();
        // 0.25 × S/ 20.00 + 0.15 × S/ 3.00 = S/ 5.00 + S/ 0.45.
        saveRecipe(shop, quarterRecipe(shop))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lines.length()").value(2))
                .andExpect(jsonPath("$.lines[0].name").value("Pollo entero"))
                .andExpect(jsonPath("$.lines[0].costCents").value(500))
                .andExpect(jsonPath("$.lines[1].costCents").value(45))
                .andExpect(jsonPath("$.costCents").value(545));
        mvc.perform(get("/api/v1/businesses/{id}/products/{p}/recipe", shop.owner().businessId(), shop.quarter()).cookie(worker(shop.owner(), "CASHIER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lines.length()").value(2))
                .andExpect(jsonPath("$.costCents").doesNotExist());
    }

    @Test
    void sellingDishTakesIngredientsAndReturnPutsThemBack() throws Exception {
        var shop = shop();
        saveRecipe(shop, quarterRecipe(shop)).andExpect(status().isOk());
        var sold = sell(shop, 3_000).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        detail(shop.owner(), shop.chicken()).andExpect(jsonPath("$.stock").value(9_250));
        detail(shop.owner(), shop.potatoes()).andExpect(jsonPath("$.stock").value(19_550));
        var saleId = JsonPath.<String>read(sold, "$.id");
        var cost = tenancy.open(shop.owner().businessId()).jdbc().queryForObject("SELECT cost_cents FROM sale_line WHERE sale_id = ?::uuid", Long.class, saleId);
        assertThat(cost).isEqualTo(1_635);

        var lineId = JsonPath.<String>read(sold, "$.lines[0].id");
        mvc.perform(signed(post("/api/v1/businesses/{id}/sales/{s}/returns", shop.owner().businessId(), saleId), shop.owner().session())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content("{\"reason\":\"Se equivocó de plato\",\"lines\":[{\"saleLineId\":\"%s\",\"quantity\":1000,\"destination\":\"SHELF\"}]}".formatted(lineId)))
                .andExpect(status().isCreated());
        detail(shop.owner(), shop.chicken()).andExpect(jsonPath("$.stock").value(9_500));
        detail(shop.owner(), shop.potatoes()).andExpect(jsonPath("$.stock").value(19_700));
    }

    @Test
    void missingIngredientNamesIt() throws Exception {
        var shop = shop();
        saveRecipe(shop, quarterRecipe(shop)).andExpect(status().isOk());
        tenancy.open(shop.owner().businessId()).jdbc().update("UPDATE sale_setting SET allow_sale_without_stock = false");
        // Ten chickens make forty quarters: the forty-first has no chicken left.
        sell(shop, 41_000).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INSUFFICIENT_STOCK"))
                .andExpect(jsonPath("$.detail").value(containsString("Pollo entero")));
    }

    @Test
    void theCashRegisterSeesHowManyPlatesTheIngredientsAllow() throws Exception {
        var shop = shop();
        saveRecipe(shop, quarterRecipe(shop)).andExpect(status().isOk());
        mvc.perform(get("/api/v1/businesses/{id}/branches/{b}/sale-catalog", shop.owner().businessId(), branch(shop.owner())).cookie(shop.owner().session())
                        .param("search", "1/4 de pollo"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].availability").value("AVAILABLE"))
                .andExpect(jsonPath("$.items[0].available").value(40_000));
    }

    @Test
    void marginsShowDishProfit() throws Exception {
        var shop = shop();
        saveRecipe(shop, quarterRecipe(shop)).andExpect(status().isOk());
        mvc.perform(get("/api/v1/businesses/{id}/branches/{b}/thin-margins", shop.owner().businessId(), branch(shop.owner())).param("target", "50")
                        .cookie(shop.owner().session()))
                .andExpect(jsonPath("$.items[?(@.productId=='%s')].marginPercent".formatted(shop.quarter())).value(45));
    }

    @Test
    void aDishKeepsNoStockAndAnIngredientIsNoDish() throws Exception {
        var shop = shop();
        var withStock = shop.chicken();
        mvc.perform(signed(put("/api/v1/businesses/{id}/products/{p}/recipe", shop.owner().businessId(), withStock), shop.owner().session())
                        .content("{\"lines\":[{\"ingredientId\":\"%s\",\"quantity\":100}]}".formatted(shop.potatoes())))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("RECIPE_WITH_STOCK"));
        saveRecipe(shop, quarterRecipe(shop)).andExpect(status().isOk());
        var movement = "{\"productId\":\"%s\",\"branchId\":\"%s\",\"action\":\"%s\",\"quantity\":%d,\"totalCostCents\":0}";
        mvc.perform(signed(post("/api/v1/businesses/{id}/stock-movements", shop.owner().businessId()), shop.owner().session())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content(movement.formatted(shop.quarter(), branch(shop.owner()), "OPENING", 5_000)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("DISH_HAS_RECIPE"));
        mvc.perform(signed(post("/api/v1/businesses/{id}/stock-movements", shop.owner().businessId()), shop.owner().session())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content(movement.formatted(shop.quarter(), branch(shop.owner()), "COUNT", 0)))
                .andExpect(status().isCreated());
        var combo = product(shop.owner(), "Combo familiar", "UNIT", 6_000);
        mvc.perform(signed(put("/api/v1/businesses/{id}/products/{p}/recipe", shop.owner().businessId(), combo), shop.owner().session())
                        .content("{\"lines\":[{\"ingredientId\":\"%s\",\"quantity\":1000}]}".formatted(shop.quarter())))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("RECIPE_NESTED"));
    }

    @Test
    void onlyWhoManagesProductsWritesRecipesAndOnlyWithTheAbility() throws Exception {
        var shop = shop();
        mvc.perform(signed(put("/api/v1/businesses/{id}/products/{p}/recipe", shop.owner().businessId(), shop.quarter()), worker(shop.owner(), "CASHIER"))
                        .content("{\"lines\":[%s]}".formatted(quarterRecipe(shop))))
                .andExpect(status().isForbidden());
        tenancy.open(shop.owner().businessId()).jdbc().update("DELETE FROM business_capability WHERE capability = 'RECIPES'");
        saveRecipe(shop, quarterRecipe(shop)).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("RECIPES_NOT_ENABLED"));
    }

    @Test
    void recipeRulesRoundAndLimit() {
        assertThat(RecipeRules.ingredientQuantity(250, 3_000)).isEqualTo(750);
        assertThat(RecipeRules.ingredientQuantity(333, 1_500)).isEqualTo(500);
        assertThat(RecipeRules.dishShortage(250, 250, 3_000)).isEqualTo(1_000);
        assertThat(RecipeRules.dishShortage(0, 250, 3_000)).isZero();
        var dish = UUID.randomUUID();
        var thirtyOne = Collections.nCopies(31, new RecipeLineRequest(UUID.randomUUID(), null, 100));
        assertThatThrownBy(() -> RecipeRules.check(dish, thirtyOne)).isInstanceOf(DomainException.class).hasMessageContaining("30");
        var twice = UUID.randomUUID();
        assertThatThrownBy(() -> RecipeRules.check(dish, java.util.List.of(new RecipeLineRequest(twice, null, 1), new RecipeLineRequest(twice, null, 2))))
                .isInstanceOf(DomainException.class);
    }

    private ResultActions sell(Shop shop, long quantity) throws Exception {
        return mvc.perform(signed(post("/api/v1/businesses/{id}/sales", shop.owner().businessId()), shop.owner().session())
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .content("{\"branchId\":\"%s\",\"payment\":{\"method\":\"CASH\"},\"lines\":[{\"productId\":\"%s\",\"presentationId\":\"%s\",\"quantity\":%d,\"seenPriceCents\":1000}]}"
                        .formatted(branch(shop.owner()), shop.quarter(), shop.quarterPresentation(), quantity)));
    }

    private ResultActions detail(Owner owner, String productId) throws Exception {
        return mvc.perform(get("/api/v1/businesses/{id}/products/{p}", owner.businessId(), productId).cookie(owner.session()));
    }

    private String product(Owner owner, String name, String unit, long priceCents) throws Exception {
        var created = mvc.perform(signed(post("/api/v1/businesses/{id}/products", owner.businessId()), owner.session())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content("""
                                {"kind":"PRODUCT","name":"%s","unit":"%s","tracking":"NONE","requiresPrescription":false,
                                 "presentations":[{"name":"Unidad","factor":1000,"priceCents":%d}]}
                                """.formatted(name, unit, priceCents)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(created, "$.id");
    }

    private void stock(Owner owner, String productId, long quantity, long costCents) throws Exception {
        mvc.perform(signed(post("/api/v1/businesses/{id}/stock-movements", owner.businessId()), owner.session())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content("{\"productId\":\"%s\",\"branchId\":\"%s\",\"action\":\"OPENING\",\"quantity\":%d,\"totalCostCents\":%d}"
                                .formatted(productId, branch(owner), quantity, costCents)))
                .andExpect(status().isCreated());
    }
}
