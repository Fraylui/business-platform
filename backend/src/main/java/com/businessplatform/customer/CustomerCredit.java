package com.businessplatform.customer;

import java.util.Optional;
import java.util.UUID;

/** What the sales module may ask of a customer's credit account. Every call must run inside the sale's transaction. */
public interface CustomerCredit {

    /** A missing limit counts as zero: everything lent must then fit in the seller's role. */
    record Account(UUID customerId, String displayName, long balanceCents, Long limitCents) {}

    record Charge(UUID saleId, UUID customerId, UUID branchId, long amountCents, UUID actorId) {}

    /** Holds the customer until the sale ends, so two sales can never lend past the limit together. */
    Optional<Account> lockAccount(UUID businessId, UUID customerId);

    void charge(UUID businessId, Charge charge);

    /** What a customer returned from a credit sale, which lowers the debt. */
    record CreditBack(UUID returnId, UUID customerId, UUID branchId, long amountCents, UUID actorId) {}

    void creditBack(UUID businessId, CreditBack creditBack);
}
