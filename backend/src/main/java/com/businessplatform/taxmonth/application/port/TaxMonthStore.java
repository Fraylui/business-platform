package com.businessplatform.taxmonth.application.port;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Read-only sums over a business's sales and purchases, like the reports. */
public interface TaxMonthStore {

    /** {@code regime} is NONE, NRUS, RER, RMT or GENERAL; {@code igvPlan} is GENERAL or MYPE_REDUCED. */
    record Profile(String regime, String ruc, String igvPlan) {}

    Profile profile(UUID businessId);

    /** Sales of the period net of returns, grouped by how each product is taxed and its own rate (null: the business rate). */
    record SalesGroup(String treatment, Integer rateBasisPoints, long totalCents) {}

    List<SalesGroup> sales(UUID businessId, Instant from, Instant until);

    long netSalesTotal(UUID businessId, Instant from, Instant until);

    record Purchases(long totalCents, long taxCents) {}

    Purchases purchases(UUID businessId, LocalDate from, LocalDate until);

    /** A purchase of the threshold or more paid, at least in part, in cash. */
    record CashPurchase(UUID id, long number, LocalDate purchasedOn, String supplierName, long totalCents, long cashCents) {}

    List<CashPurchase> cashPurchases(UUID businessId, LocalDate from, LocalDate until, long thresholdCents);
}
