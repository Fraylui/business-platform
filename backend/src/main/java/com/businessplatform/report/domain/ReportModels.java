package com.businessplatform.report.domain;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** What the owner asks of the business, answered from the records that already exist. */
public final class ReportModels {

    private ReportModels() {}

    public record ReportMethodAmount(String method, long amountCents) {}

    /** The same length of time just before the period, to compare. */
    public record ReportPreviousPeriod(LocalDate from, LocalDate to, long count, long totalCents, Long grossProfitCents) {}

    /**
     * {@code returnsCents} is what was returned from the period's sales; {@code grossProfitCents} leaves out miscellaneous
     * items, discounts the returns and is null for whoever may not see costs.
     */
    public record ReportSummary(
            LocalDate from,
            LocalDate to,
            long count,
            long totalCents,
            long averageCents,
            long returnsCents,
            long netCents,
            Long grossProfitCents,
            List<ReportMethodAmount> byMethod,
            ReportPreviousPeriod previous,
            boolean onlyMine,
            long wholesaleCents,
            long wholesaleGivenUpCents) {}

    public record ReportDayAmount(LocalDate day, long count, long totalCents) {}

    public record ReportHourAmount(int hour, long count, long totalCents) {}

    /** Every day of the period and the 24 hours of the day, in Lima time, even those without sales. */
    public record ReportTimeline(List<ReportDayAmount> days, List<ReportHourAmount> hours) {}

    /** {@code quantity} is in thousandths of the base unit. */
    public record ReportProductAmount(UUID productId, String name, String unit, long quantity, long amountCents, Long profitCents) {}

    /** A product with stock that has not sold for a while; {@code valueCents} is null for whoever may not see costs. */
    public record ReportIdleProduct(UUID productId, String name, String unit, long stock, Long valueCents, Instant lastSoldAt) {}

    public record ReportPersonAmount(UUID personId, String name, long count, long totalCents) {}

    /** What each waiter served and was charged in the period: orders, dishes and their amount. */
    public record ReportWaiter(UUID personId, String name, long orders, long dishes, long totalCents) {}

    /** Why merchandise left without being sold: lost, expired, used in the business, missing at a count, or adjusted down. */
    public enum LossReason {
        LOSS,
        EXPIRED,
        INTERNAL_USE,
        COUNT_LOSS,
        ADJUSTMENT_OUT,
        /** Sent from another branch and did not arrive. */
        TRANSFER_LOSS
    }

    public record ReportLossReason(LossReason reason, long times, long valueCents) {}

    public record ReportLossProduct(UUID productId, String name, String unit, long quantity, long valueCents) {}

    public record ReportLossPerson(UUID personId, String name, long times, long valueCents) {}

    /** What left the shelves without a sale, valued at what it cost, against the period before. */
    public record ReportLosses(
            LocalDate from,
            LocalDate to,
            long valueCents,
            long previousValueCents,
            List<ReportLossReason> reasons,
            List<ReportLossProduct> products,
            List<ReportLossPerson> people) {}

    /** One sale, for the file the accountant opens in Excel. */
    public record ReportSaleRow(Instant soldAt, String code, String sellerName, String method, long totalCents) {}
}
