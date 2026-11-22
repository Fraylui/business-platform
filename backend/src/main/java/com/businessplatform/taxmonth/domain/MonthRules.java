package com.businessplatform.taxmonth.domain;

/**
 * The month's rough taxes by regime, in cents. Rates and caps are data of this class, written once with their source,
 * so a change of law changes one line. Everything here is an estimate to talk over with an accountant.
 */
public final class MonthRules {

    /** UIT 2026 (DS 301-2025-EF). */
    public static final long UIT_CENTS = 550_000;
    /** Payments from S/ 2 000 must go through a bank (Ley 28194). */
    public static final long BANKING_THRESHOLD_CENTS = 200_000;
    /** Nuevo RUS: category 1 up to S/ 5 000 a month, category 2 up to S/ 8 000, and S/ 96 000 a year, income and purchases alike. */
    public static final long NRUS_CATEGORY_1_CENTS = 500_000;
    public static final long NRUS_CATEGORY_2_CENTS = 800_000;
    public static final long NRUS_YEAR_CENTS = 9_600_000;
    public static final long NRUS_FEE_1_CENTS = 2_000;
    public static final long NRUS_FEE_2_CENTS = 5_000;
    /** Warn when 80 % of a cap is reached. */
    static final int WARN_PERCENT = 80;

    private MonthRules() {
    }

    /** What is owed (positive) or left in favour (negative): the IGV charged on sales minus the IGV paid on invoiced purchases. */
    public static long igvBalance(long salesTaxCents, long purchaseTaxCents) {
        return salesTaxCents - purchaseTaxCents;
    }

    public record IncomeAdvance(long cents, int rateBasisPoints, boolean confirmWithAccountant) {}

    /**
     * The monthly income tax payment: MYPE Tributario 1 % while the year stays within 300 UIT, then 1.5 %; RER 1.5 %
     * (final); General by its own coefficient, shown at 1.5 % as a reference to confirm. Nuevo RUS pays a fixed fee instead.
     */
    public static IncomeAdvance incomeAdvance(String regime, long netSalesCents, long yearNetSalesCents) {
        return switch (regime) {
            case "RMT" -> rate(netSalesCents, yearNetSalesCents <= 300 * UIT_CENTS ? 100 : 150, false);
            case "RER" -> rate(netSalesCents, 150, false);
            case "GENERAL" -> rate(netSalesCents, 150, true);
            default -> new IncomeAdvance(0, 0, false);
        };
    }

    private static IncomeAdvance rate(long base, int basisPoints, boolean confirm) {
        return new IncomeAdvance(Math.floorDiv(base * basisPoints + 5_000, 10_000), basisPoints, confirm);
    }

    public enum NrusCategory { ONE, TWO, OVER }

    /** The category is set by the larger of the month's income and purchases. */
    public static NrusCategory nrusCategory(long incomeCents, long purchasesCents) {
        var larger = Math.max(incomeCents, purchasesCents);
        if (larger <= NRUS_CATEGORY_1_CENTS) {
            return NrusCategory.ONE;
        }
        return larger <= NRUS_CATEGORY_2_CENTS ? NrusCategory.TWO : NrusCategory.OVER;
    }

    public static long nrusFee(NrusCategory category) {
        return switch (category) {
            case ONE -> NRUS_FEE_1_CENTS;
            case TWO -> NRUS_FEE_2_CENTS;
            case OVER -> 0;
        };
    }

    /** True once {@code amount} reaches 80 % of {@code cap}. */
    public static boolean near(long amountCents, long capCents) {
        return amountCents * 100 >= capCents * WARN_PERCENT;
    }
}
