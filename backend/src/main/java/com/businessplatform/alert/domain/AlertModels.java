package com.businessplatform.alert.domain;

import java.util.List;

/** What needs the owner's attention, said in one line and linked to where it is solved. */
public final class AlertModels {

    private AlertModels() {}

    public enum AlertKind {
        LOW_STOCK,
        EXPIRING,
        OVERDUE_CREDIT,
        WALLET_PENDING,
        SUPPLIER_DUE,
        LAYAWAY_OVERDUE,
        WORK_ORDER_LATE,
        NRUS_LIMIT
    }

    public enum NrusCategory {
        ONE,
        TWO
    }

    /** {@code link} is the screen where the alert is solved. */
    public record AlertView(AlertKind kind, int count, String title, String detail, String link) {}

    public record AlertList(List<AlertView> alerts, List<AlertKind> muted) {}

    /**
     * Zero days turns a day-based alert off; no category turns the tax regime alert off; no hour turns the daily summary
     * off. {@code expiryAlertDays} comes from the products settings and is shown here only to explain it.
     */
    public record AlertSettings(
            boolean lowStock,
            boolean expiring,
            int overdueCreditDays,
            boolean walletPending,
            int supplierDueDays,
            boolean layawayOverdue,
            boolean workOrderLate,
            NrusCategory nrusCategory,
            Integer dailySummaryHour,
            int expiryAlertDays) {}
}
