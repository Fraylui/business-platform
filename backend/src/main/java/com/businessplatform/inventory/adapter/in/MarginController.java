package com.businessplatform.inventory.adapter.in;

import com.businessplatform.identity.AuthenticatedPerson;
import com.businessplatform.inventory.application.MarginUseCases;
import com.businessplatform.inventory.domain.MarginRules.MarginList;
import com.businessplatform.team.BusinessAccess;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Prices that leave too little over their cost, and the one-step fix. */
@RestController
@RequestMapping("/api/v1/businesses/{businessId}")
class MarginController {

    private final BusinessAccess access;
    private final MarginUseCases margins;

    MarginController(BusinessAccess access, MarginUseCases margins) {
        this.access = access;
        this.margins = margins;
    }

    record PriceRequest(@NotNull @PositiveOrZero Long seenPriceCents, @NotNull @PositiveOrZero Long newPriceCents) {}

    @GetMapping("/branches/{branchId}/thin-margins")
    MarginList thin(
            @AuthenticationPrincipal AuthenticatedPerson person,
            @PathVariable UUID businessId,
            @PathVariable UUID branchId,
            @RequestParam(defaultValue = "20") int target) {
        return margins.thin(access.enter(person, businessId), branchId, target);
    }

    /** Setting a price is the same whether sent once or twice, and fails if someone changed it meanwhile. */
    @PutMapping("/products/{productId}/presentations/{presentationId}/price")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void changePrice(
            @AuthenticationPrincipal AuthenticatedPerson person,
            @PathVariable UUID businessId,
            @PathVariable UUID productId,
            @PathVariable UUID presentationId,
            @Valid @RequestBody PriceRequest request) {
        margins.changePrice(access.enter(person, businessId), productId, presentationId, request.seenPriceCents(), request.newPriceCents());
    }
}
