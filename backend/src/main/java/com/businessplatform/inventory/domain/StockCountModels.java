package com.businessplatform.inventory.domain;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** A guided count of a branch, as each person may see it. */
public final class StockCountModels {

    private StockCountModels() {}

    public enum CountStatus {
        OPEN,
        CONFIRMED,
        CANCELLED
    }

    /**
     * One counted item. Whoever only counts sees what they counted; the expected stock and the difference are for whoever may
     * adjust stock, and the value of the difference for whoever sees costs.
     */
    public record CountLine(
            UUID productId,
            UUID variantId,
            String name,
            String unit,
            long counted,
            Long expected,
            Long difference,
            Long differenceValueCents,
            String countedBy,
            Instant countedAt) {}

    public record CountPending(UUID productId, UUID variantId, String name, String unit) {}

    public record StockCount(
            UUID id,
            UUID branchId,
            String name,
            CountStatus status,
            Instant startedAt,
            String startedBy,
            List<CountLine> lines,
            List<CountPending> pending,
            long pendingTotal,
            Long missingValueCents,
            Long foundValueCents,
            boolean mayConfirm) {}

    /** How many items changed, and how many were left out because they can no longer be counted this way. */
    public record CountConfirmed(UUID id, int adjusted, int skipped, long movements) {}
}
