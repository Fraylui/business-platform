package com.businessplatform.inventory.adapter.in;

import com.businessplatform.identity.AuthenticatedPerson;
import com.businessplatform.inventory.application.RecipeUseCases;
import com.businessplatform.inventory.domain.RecipeModels.RecipeRequest;
import com.businessplatform.inventory.domain.RecipeModels.RecipeView;
import com.businessplatform.team.BusinessAccess;
import com.businessplatform.team.Permission;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The ingredients of a dish and what one plate costs. */
@RestController
@RequestMapping("/api/v1/businesses/{businessId}/products/{productId}/recipe")
class RecipeController {

    private final BusinessAccess access;
    private final RecipeUseCases recipes;

    RecipeController(BusinessAccess access, RecipeUseCases recipes) {
        this.access = access;
        this.recipes = recipes;
    }

    @GetMapping
    RecipeView recipe(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @PathVariable UUID productId) {
        return recipes.recipe(access.enter(person, businessId), productId);
    }

    @PutMapping
    RecipeView replace(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @PathVariable UUID productId,
                       @RequestBody RecipeRequest request) {
        return recipes.replace(access.require(person, businessId, Permission.PRODUCT_MANAGE), productId, request);
    }
}
