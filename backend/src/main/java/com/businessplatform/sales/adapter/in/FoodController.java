package com.businessplatform.sales.adapter.in;

import com.businessplatform.identity.AuthenticatedPerson;
import com.businessplatform.sales.application.FoodUseCases;
import com.businessplatform.sales.domain.FoodModels.FoodSettings;
import com.businessplatform.team.BusinessAccess;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** How the food business works: when ingredients leave the stock, splitting the bill, closing the cash and takeaway names. */
@RestController
@RequestMapping("/api/v1/businesses/{businessId}")
class FoodController {

    private final BusinessAccess access;
    private final FoodUseCases food;

    FoodController(BusinessAccess access, FoodUseCases food) {
        this.access = access;
        this.food = food;
    }

    @GetMapping("/food-settings")
    FoodSettings settings(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId) {
        return food.settings(access.enter(person, businessId));
    }

    @GetMapping("/branches/{branchId}/sold-out")
    List<UUID> soldOut(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @PathVariable UUID branchId) {
        return food.soldOut(access.enter(person, businessId), branchId);
    }

    @PutMapping("/branches/{branchId}/sold-out/{productId}")
    List<UUID> markSoldOut(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @PathVariable UUID branchId,
                           @PathVariable UUID productId) {
        return food.markSoldOut(access.enter(person, businessId), branchId, productId, true);
    }

    @DeleteMapping("/branches/{branchId}/sold-out/{productId}")
    List<UUID> clearSoldOut(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @PathVariable UUID branchId,
                            @PathVariable UUID productId) {
        return food.markSoldOut(access.enter(person, businessId), branchId, productId, false);
    }

    @PutMapping("/food-settings")
    FoodSettings save(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @RequestBody FoodSettings settings) {
        return food.saveSettings(access.enter(person, businessId), settings);
    }
}
