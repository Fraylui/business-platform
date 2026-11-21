package com.businessplatform.purchase.domain;

import java.util.List;
import java.util.UUID;

/** What to buy again, and from whom, so the best sellers never run out. Quantities are thousandths of the base unit. */
public final class ReorderModels {

    private ReorderModels() {}

    /** How much of a product moves and how much is left, at one branch. */
    public record Demand(long stock, long soldLately, int days, long minimum) {}

    public record ReorderItem(
            UUID productId,
            UUID variantId,
            String name,
            String unit,
            long stock,
            long minimum,
            long perDay,
            Integer daysLeft,
            long suggested,
            String presentationName,
            long presentationFactor,
            long presentations,
            Long unitCostCents,
            Long costCents) {}

    /** Everything to ask one supplier for; a null supplier groups what was never bought from anyone. */
    public record ReorderGroup(UUID supplierId, String supplierName, String phone, List<ReorderItem> items, Long costCents) {}

    public record ReorderList(int coverDays, int soldDays, List<ReorderGroup> groups) {}
}
