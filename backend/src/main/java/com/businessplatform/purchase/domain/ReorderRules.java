package com.businessplatform.purchase.domain;

import com.businessplatform.purchase.domain.ReorderModels.Demand;

/** How much to buy so the shelf lasts the days chosen, and never falls under the product's minimum. */
public final class ReorderRules {

    private ReorderRules() {}

    /** What sells in an average day, in thousandths. */
    public static long perDay(Demand demand) {
        return demand.days() <= 0 ? 0 : Math.ceilDiv(demand.soldLately(), demand.days());
    }

    /** Whole days the stock lasts at the current pace, or null when nothing has sold lately. */
    public static Integer daysLeft(Demand demand) {
        var perDay = perDay(demand);
        return perDay == 0 ? null : (int) Math.min(999, demand.stock() / perDay);
    }

    /** What to buy, in thousandths: enough for the days chosen and at least the minimum. Zero when nothing is needed. */
    public static long suggested(Demand demand, int coverDays) {
        var target = Math.max(demand.minimum(), Math.multiplyExact(perDay(demand), coverDays));
        return Math.max(0, target - demand.stock());
    }

    /** How many packs of the size usually bought cover what is needed, rounding up. */
    public static long packs(long suggested, long factor) {
        return factor <= 0 ? 0 : Math.ceilDiv(suggested, factor);
    }
}
