package com.businessplatform.customer;

import java.util.UUID;

/**
 * What other modules may ask about a customer: who to name on a receipt, and whether the business's own rules let
 * them lend to that customer. Each business decides which data it asks for and when.
 */
public interface CustomerDirectory {

    /** {@code documentType} is NONE, DNI, RUC or FOREIGNER_CARD; {@code name} is the legal name of a company or a person's full name. */
    record Buyer(UUID customerId, String documentType, String documentNumber, String name) {}

    /** The customer as a receipt names them. On an invoice, the business's own "when invoicing" rules are checked first. */
    Buyer buyer(UUID businessId, UUID customerId, boolean invoice);

    /** Refuses, in words for the counter, when the business asks for data at credit time that this customer lacks. */
    void requireForCredit(UUID businessId, UUID customerId);
}
