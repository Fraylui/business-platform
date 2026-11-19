package com.businessplatform.cash;

import java.util.UUID;

/** What other modules may ask of the cash module. Every call must run inside the caller's transaction. */
public interface SaleCash {

    enum Method {
        CASH,
        YAPE,
        PLIN,
        TRANSFER,
        CARD
    }

    record SaleIncome(UUID saleId, UUID branchId, UUID sellerId, Method method, long amountCents) {}

    /** Money received for a debt. {@code creditMovementId} is the payment in the customer's account. */
    record CollectionIncome(UUID creditMovementId, UUID branchId, UUID receiverId, Method method, long amountCents) {}

    /** Records the money of a sale, and refuses it when the branch needs an open register first. */
    void recordSale(UUID businessId, SaleIncome income);

    /** Records a payment of a debt like a sale: it needs the same open register and adds to the expected cash. */
    void recordCollection(UUID businessId, CollectionIncome income);

    /** Cash taken from the drawer to pay a supplier. {@code purchasePaymentId} is the payment of the purchase. */
    record SupplierPayment(UUID purchasePaymentId, UUID branchId, UUID payerId, long amountCents) {}

    /**
     * Takes the cash out like an expense. With an open register it must be the payer's register and it can never take
     * more cash than the register should hold.
     */
    void recordSupplierPayment(UUID businessId, SupplierPayment payment);
}
