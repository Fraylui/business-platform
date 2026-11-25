package com.businessplatform.category;

/** The extras a business pays for on top of its plan, as other modules and the internal panel name them. */
public enum PaidExtra {
    /** Receipts, invoices and credit notes sent to the tax office. */
    ELECTRONIC_INVOICING,
    /** Comparing the month's records with what SUNAT has in the SIRE. */
    SUNAT_CHECK,
    /** Prices by quantity and by kind of customer, and quotes. */
    WHOLESALE
}
