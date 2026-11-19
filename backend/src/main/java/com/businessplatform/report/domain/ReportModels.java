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
            boolean onlyMine) {}

    public record ReportDayAmount(LocalDate day, long count, long totalCents) {}

    public record ReportHourAmount(int hour, long count, long totalCents) {}

    /** Every day of the period and the 24 hours of the day, in Lima time, even those without sales. */
    public record ReportTimeline(List<ReportDayAmount> days, List<ReportHourAmount> hours) {}

    /** {@code quantity} is in thousandths of the base unit. */
    public record ReportProductAmount(UUID productId, String name, String unit, long quantity, long amountCents, Long profitCents) {}

    /** A product with stock that has not sold for a while; {@code valueCents} is null for whoever may not see costs. */
    public record ReportIdleProduct(UUID productId, String name, String unit, long stock, Long valueCents, Instant lastSoldAt) {}

    public record ReportPersonAmount(UUID personId, String name, long count, long totalCents) {}

    /** One sale, for the file the accountant opens in Excel. */
    public record ReportSaleRow(Instant soldAt, String code, String sellerName, String method, long totalCents) {}
}
