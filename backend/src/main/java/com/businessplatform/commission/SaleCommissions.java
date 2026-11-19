package com.businessplatform.commission;

import java.util.List;
import java.util.UUID;

/** What the sales module tells commissions. Every call must run inside the sale's transaction. */
public interface SaleCommissions {

    /**
     * One line just sold. {@code quantity} is in thousandths of its presentation; {@code listTotalCents} is what it would cost
     * at the normal price and {@code chargedTotalCents} what was actually charged.
     */
    record SoldLine(UUID saleLineId, UUID productId, long quantity, long listTotalCents, long chargedTotalCents, UUID attendedBy) {}

    /** Does nothing when the business does not use commissions or the product has no rule. */
    void recordSale(UUID businessId, UUID branchId, UUID sellerId, List<SoldLine> lines);

    /** Part of a sold line came back. Both quantities are in thousandths of its presentation. */
    record ReturnedLine(UUID saleLineId, long returnedQuantity, long soldQuantity) {}

    /** What was earned on the returned part is taken back in the same proportion. */
    void recordReturn(UUID businessId, UUID returnId, List<ReturnedLine> lines);
}
