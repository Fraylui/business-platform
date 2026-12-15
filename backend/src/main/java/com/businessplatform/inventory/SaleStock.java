package com.businessplatform.inventory;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** What the sales module may ask of inventory. Every call must run inside the sale's transaction. */
public interface SaleStock {

    record Variant(UUID id, String name) {}

    record Presentation(UUID id, String name, long factor, long priceCents) {}

    record Sellable(
            UUID id,
            String name,
            boolean service,
            boolean wholeUnitsOnly,
            boolean requiresPrescription,
            boolean controlled,
            boolean active,
            List<Variant> variants,
            List<Presentation> presentations) {}

    /**
     * A sale takes goods for good; a layaway holds them aside until it is delivered or cancelled; waste is food the
     * kitchen cooked and nobody paid for, which leaves as a loss.
     */
    enum Purpose {
        SALE,
        LAYAWAY,
        WASTE
    }

    /** {@code quantity} is in thousandths of the base unit. */
    record Withdrawal(
            UUID operationId,
            UUID productId,
            UUID variantId,
            UUID branchId,
            long quantity,
            List<String> serials,
            boolean allowShortage,
            LocalDate today,
            UUID actorId,
            Purpose purpose) {}

    /** {@code shortage} is what was sold beyond the registered stock. */
    record Withdrawn(long costCents, long shortage) {}

    /** Holds the product until the sale ends, so two sales can never take the same stock. */
    Optional<Sellable> lockForSale(UUID businessId, UUID productId);

    Withdrawn withdraw(UUID businessId, Withdrawal withdrawal);

    /** Whether a presentation was sold at this price, before a change made at or after {@code since}. */
    boolean hadPriceSince(UUID businessId, UUID productId, String presentationName, long priceCents, Instant since);

    /**
     * Goods that go back on the shelf, to the same lots and serials the operation took: a sale's return or a layaway that
     * ends. {@code valueCents} is the cost they carried when taken. {@code quantity} is in thousandths of the base unit.
     */
    record TakeBack(
            UUID returnId,
            UUID saleId,
            UUID productId,
            UUID variantId,
            UUID branchId,
            long quantity,
            long valueCents,
            List<String> serials,
            UUID actorId,
            Purpose purpose) {}

    void takeBack(UUID businessId, TakeBack takeBack);
}
