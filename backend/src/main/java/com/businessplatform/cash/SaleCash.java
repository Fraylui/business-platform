package com.businessplatform.cash;

import java.util.UUID;

/** What the sales module may ask of the cash module. It must run inside the sale's transaction. */
public interface SaleCash {

    enum Method {
        CASH,
        YAPE,
        PLIN,
        TRANSFER,
        CARD
    }

    record SaleIncome(UUID saleId, UUID branchId, UUID sellerId, Method method, long amountCents) {}

    /** Records the money of a sale, and refuses it when the branch needs an open register first. */
    void recordSale(UUID businessId, SaleIncome income);
}
