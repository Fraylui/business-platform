package com.businessplatform.inventory.domain;

import java.util.List;
import java.util.UUID;

/** What each price leaves over its cost, and the price that would leave the margin the owner wants. */
public final class MarginRules {

    private MarginRules() {}

    public record MarginItem(
            UUID productId,
            UUID presentationId,
            String name,
            long priceCents,
            long costCents,
            int marginPercent,
            long suggestedPriceCents) {}

    public record MarginList(int targetPercent, List<MarginItem> items) {}

    /** Margin over the price, in whole percent, rounded down so a thin margin never looks better than it is. */
    public static int marginPercent(long priceCents, long costCents) {
        if (priceCents <= 0) {
            return -100;
        }
        return (int) Math.max(-100, Math.floorDiv((priceCents - costCents) * 100, priceCents));
    }

    /** The price that leaves the target margin, rounded up to ten céntimos as prices are written on a shelf. */
    public static long suggestedPrice(long costCents, int targetPercent) {
        var exact = Math.ceilDiv(costCents * 100, 100 - targetPercent);
        return Math.ceilDiv(exact, 10) * 10;
    }
}
