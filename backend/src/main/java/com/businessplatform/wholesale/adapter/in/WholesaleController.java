package com.businessplatform.wholesale.adapter.in;

import com.businessplatform.identity.AuthenticatedPerson;
import com.businessplatform.team.BusinessAccess;
import com.businessplatform.wholesale.application.WholesaleUseCases;
import com.businessplatform.wholesale.application.WholesaleUseCases.FixedPrice;
import com.businessplatform.wholesale.application.WholesaleUseCases.TypeDraft;
import com.businessplatform.wholesale.application.port.WholesaleStore.PresentationTiers;
import com.businessplatform.wholesale.application.port.WholesaleStore.TypeView;
import com.businessplatform.wholesale.WholesalePricing.WholesaleSnapshot;
import com.businessplatform.wholesale.WholesaleModels.PriceTier;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Prices by quantity on each presentation, and the kinds of customer with their prices. */
@RestController
@RequestMapping("/api/v1/businesses/{businessId}")
class WholesaleController {

    private static final long MAX_PRICE = 100_000_000L;
    private static final long MAX_QUANTITY = 1_000_000L;

    private final BusinessAccess access;
    private final WholesaleUseCases wholesale;

    WholesaleController(BusinessAccess access, WholesaleUseCases wholesale) {
        this.access = access;
        this.wholesale = wholesale;
    }

    record TierRequest(@PositiveOrZero @Max(MAX_QUANTITY) long minQuantity, @PositiveOrZero @Max(MAX_PRICE) long priceCents) {}

    /** Up to four arrive so the rule, not the size check, explains that three is the most. */
    record TiersRequest(@NotNull @Size(max = 4) List<@NotNull @Valid TierRequest> tiers) {}

    record FixedPriceRequest(@NotNull UUID presentationId, @PositiveOrZero @Max(MAX_PRICE) long priceCents) {}

    record TypeRequest(@NotBlank @Size(max = 60) String name, @PositiveOrZero @Max(100) int percentOff, @NotNull @Size(max = 500) List<@NotNull @Valid FixedPriceRequest> fixedPrices) {

        TypeDraft toDraft() {
            return new TypeDraft(name, percentOff, fixedPrices.stream().map(price -> new FixedPrice(price.presentationId(), price.priceCents())).toList());
        }
    }

    record CreatedType(UUID id) {}

    @GetMapping("/products/{productId}/tiers")
    List<PresentationTiers> tiers(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @PathVariable UUID productId) {
        return wholesale.tiersOfProduct(access.enter(person, businessId), productId);
    }

    @PutMapping("/products/{productId}/presentations/{presentationId}/tiers")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void replaceTiers(
            @AuthenticationPrincipal AuthenticatedPerson person,
            @PathVariable UUID businessId,
            @PathVariable UUID productId,
            @PathVariable UUID presentationId,
            @Valid @RequestBody TiersRequest request) {
        var tiers = request.tiers().stream().map(tier -> new PriceTier(tier.minQuantity(), tier.priceCents())).toList();
        wholesale.replaceTiers(access.enter(person, businessId), productId, presentationId, tiers);
    }

    @GetMapping("/customer-types")
    List<TypeView> types(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId) {
        return wholesale.types(access.enter(person, businessId));
    }

    @PostMapping("/customer-types")
    @ResponseStatus(HttpStatus.CREATED)
    CreatedType createType(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @Valid @RequestBody TypeRequest request) {
        return new CreatedType(wholesale.createType(access.enter(person, businessId), request.toDraft()));
    }

    @PutMapping("/customer-types/{typeId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void updateType(
            @AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @PathVariable UUID typeId, @Valid @RequestBody TypeRequest request) {
        wholesale.updateType(access.enter(person, businessId), typeId, request.toDraft());
    }

    @DeleteMapping("/customer-types/{typeId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteType(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @PathVariable UUID typeId) {
        wholesale.deleteType(access.enter(person, businessId), typeId);
    }

    @GetMapping("/wholesale/snapshot")
    WholesaleSnapshot snapshot(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId) {
        return wholesale.snapshot(access.enter(person, businessId));
    }
}
