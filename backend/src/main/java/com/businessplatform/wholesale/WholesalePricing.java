package com.businessplatform.wholesale;

import com.businessplatform.team.AccessContext;
import com.businessplatform.wholesale.WholesaleModels.CustomerType;
import com.businessplatform.wholesale.WholesaleModels.PriceSource;
import com.businessplatform.wholesale.WholesaleModels.PriceTier;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** What other modules may ask about wholesale prices. */
public interface WholesalePricing {

    /** What the counter needs, also without internet: every tier by presentation and every kind of customer. */
    record WholesaleSnapshot(Map<UUID, List<PriceTier>> tiersByPresentation, List<CustomerType> types) {}

    /** How one sale prices its lines. Off, every line takes its normal price; {@code type} is null without a customer type. */
    record SalePricing(boolean enabled, CustomerType type) {

        public static final SalePricing NORMAL = new SalePricing(false, null);
    }

    /** Refuses unless the person may give customers a type and the type exists; a null type is always fine. */
    void requireAssignable(AccessContext context, UUID typeId);

    /** Not found when {@code customerId} names nobody; a null customer still gets prices by quantity. */
    SalePricing forSale(UUID businessId, UUID customerId);

    List<PriceTier> tiers(UUID businessId, UUID presentationId);

    /**
     * Why a sale made without internet saw this price, if the business offered it for this presentation at any moment
     * since {@code since}: a tier, or the customer's type, today or before a change. Empty when it never did.
     */
    Optional<PriceSource> offeredSince(UUID businessId, UUID presentationId, CustomerType type, long normalPriceCents, long seenPriceCents, Instant since);
}
