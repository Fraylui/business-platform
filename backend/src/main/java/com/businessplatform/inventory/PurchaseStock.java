package com.businessplatform.inventory;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** What the purchases module may ask of inventory. Every call must run inside the purchase's transaction. */
public interface PurchaseStock {

    /**
     * Goods received in one presentation. {@code quantity} is in thousandths of that presentation and {@code costCents}
     * is the value that enters the shelf, already without the IGV when the business recovers it.
     */
    record Receipt(
            UUID operationId,
            UUID productId,
            UUID variantId,
            UUID presentationId,
            UUID branchId,
            long quantity,
            long costCents,
            String lotCode,
            LocalDate expiresOn,
            List<String> serials,
            UUID actorId) {}

    /** What was received, named as the purchase must remember it. {@code baseQuantity} is in thousandths of the base unit. */
    record Received(UUID productId, UUID variantId, String productName, String presentationName, long baseQuantity) {}

    /** Adds the goods to the stock ledger as a purchase, with lots, expiry and serials as the product requires. */
    Received receive(UUID businessId, Receipt receipt);

    /** Changes one presentation's price only if it is still the price the person saw. */
    record PriceChange(UUID productId, UUID presentationId, long seenPriceCents, long newPriceCents, UUID actorId) {}

    void changePrice(UUID businessId, PriceChange change);
}
