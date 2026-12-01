package com.businessplatform.category.domain;

/**
 * Abilities the platform knows how to perform. Categories only combine them, so a new category
 * needs code only when it requires an ability that does not exist here yet.
 */
public enum BusinessCapability {
    EXPIRY_TRACKING,
    SALE_PRESENTATIONS,
    WEIGHT_AND_MEASURE,
    VARIANTS,
    SERIAL_NUMBERS,
    WARRANTY,
    VEHICLE_COMPATIBILITY,
    PRESCRIPTIONS,
    SERVICES,
    STAFF_COMMISSIONS,
    COMBOS,
    MISC_ITEMS,
    CUSTOMER_CREDIT,
    WORK_ORDERS,
    /** Booking customers with a professional at a time, and charging the appointment. */
    APPOINTMENTS,
    /** Paid extra: receipts, invoices and credit notes sent to the tax office. */
    ELECTRONIC_INVOICING,
    /** Paid extra: comparing the month with the SIRE records SUNAT keeps. */
    SUNAT_CHECK,
    /** Paid extra: lower prices by quantity or by kind of customer, and quotes that turn into a sale. */
    WHOLESALE,
    /** Tables of each branch, with an open order per table that is charged when the customer leaves. */
    TABLE_SERVICE,
    /** Orders to take away, called by a number that starts again each day. */
    TAKEAWAY_ORDERS,
    /** A screen in the kitchen that shows each round as it is sent and marks it ready. */
    KITCHEN_SCREEN,
    /** A printed kitchen ticket for each round sent. */
    KITCHEN_TICKET,
    /** Dishes that take their ingredients from stock, and the cost of each dish. */
    RECIPES;

    /**
     * A paid extra is turned on by the platform when the business pays for it, never by the business itself; the
     * free abilities stay in the owner's hands.
     */
    public boolean paid() {
        return this == ELECTRONIC_INVOICING || this == SUNAT_CHECK || this == WHOLESALE;
    }
}
