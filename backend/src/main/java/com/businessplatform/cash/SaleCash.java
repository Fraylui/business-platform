package com.businessplatform.cash;

import java.time.LocalDate;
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

    /**
     * Money from a sale. {@code soldOn} is set for a sale made without internet: it counts on the day it happened, and it
     * goes to the register open now or, with none open, to the day's money without a register, to settle later.
     */
    record SaleIncome(UUID saleId, UUID branchId, UUID sellerId, Method method, long amountCents, LocalDate soldOn) {

        public SaleIncome(UUID saleId, UUID branchId, UUID sellerId, Method method, long amountCents) {
            this(saleId, branchId, sellerId, method, amountCents, null);
        }
    }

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

    /** Commissions paid in cash leave the register, never more than it holds. */
    record CommissionPayment(UUID commissionPaymentId, UUID branchId, UUID payerId, long amountCents) {}

    void recordCommissionPayment(UUID businessId, CommissionPayment payment);

    /** Money given back for a return or a void, by the method chosen. */
    record Refund(UUID returnId, UUID branchId, UUID actorId, Method method, long amountCents) {}

    /** Cash needs the person's open register when the branch works with one, and never takes more than it holds. */
    void recordRefund(UUID businessId, Refund refund);

    /** An installment toward a layaway, which enters the register like any collection. */
    record LayawayIncome(UUID paymentId, UUID branchId, UUID receiverId, Method method, long amountCents) {}

    void recordLayawayPayment(UUID businessId, LayawayIncome income);

    /** What a cancelled layaway gives back, under the same rules as any refund. */
    record LayawayRefund(UUID layawayId, UUID branchId, UUID actorId, Method method, long amountCents) {}

    void recordLayawayRefund(UUID businessId, LayawayRefund refund);
}
