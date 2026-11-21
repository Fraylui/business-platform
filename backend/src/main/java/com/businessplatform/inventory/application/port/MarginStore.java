package com.businessplatform.inventory.application.port;

import java.util.List;
import java.util.UUID;

/** Prices next to what the stock on hand cost, at one branch. */
public interface MarginStore {

    boolean branchExists(UUID businessId, UUID branchId);

    /** One row per priced presentation of an active product with stock at the branch; cost is the average of that stock. */
    record PricedCost(UUID productId, UUID presentationId, String name, long priceCents, long costCents) {}

    List<PricedCost> pricedCosts(UUID businessId, UUID branchId);
}
