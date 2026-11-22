package com.businessplatform.einvoice;

import java.time.LocalDate;

/**
 * The IGV rate (IGV plus municipal promotion tax) on a day, by the business's plan. Shared by invoicing and by the
 * monthly tax summary, so the law lives in one place. The reduced MYPE rate for restaurants and hotels (Ley 31556 and
 * its extension) is 10.5 % in 2026 and 15 % in 2027, then ends: to be confirmed with an accountant.
 */
public final class IgvRates {

    public static final int STANDARD_BASIS_POINTS = 1_800;

    private IgvRates() {
    }

    /** {@code plan} is GENERAL or MYPE_REDUCED. */
    public static int basisPoints(String plan, LocalDate day) {
        if ("MYPE_REDUCED".equals(plan)) {
            if (day.getYear() == 2026) {
                return 1_050;
            }
            if (day.getYear() == 2027) {
                return 1_500;
            }
        }
        return STANDARD_BASIS_POINTS;
    }

    /** The value without tax inside a price that includes it, rounded half up; the tax is what remains. */
    public static long valueWithoutTax(long totalCents, int basisPoints) {
        return Math.floorDiv(totalCents * 10_000L * 2 + (10_000L + basisPoints), (10_000L + basisPoints) * 2);
    }
}
