package com.businessplatform.commission.domain;

import com.businessplatform.commission.domain.CommissionModels.RuleKind;
import java.math.BigDecimal;
import java.math.RoundingMode;

/** The arithmetic of commissions, always in whole cents rounded half up. */
public final class CommissionRules {

    private static final long ONE = 1_000;
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private CommissionRules() {}

    /** A percentage with up to two decimals, from 0.01 % to 100 %, kept as basis points. */
    public static int basisPoints(BigDecimal percent) {
        if (percent == null || percent.stripTrailingZeros().scale() > 2) {
            throw invalid();
        }
        var points = percent.multiply(HUNDRED).setScale(0, RoundingMode.HALF_UP);
        if (points.signum() <= 0 || points.compareTo(BigDecimal.valueOf(10_000)) > 0) {
            throw invalid();
        }
        return points.intValueExact();
    }

    public static BigDecimal percent(int basisPoints) {
        return BigDecimal.valueOf(basisPoints, 2).stripTrailingZeros();
    }

    /** A percentage applies to the base; a fixed amount is paid per unit sold. */
    public static long amount(RuleKind kind, Integer basisPoints, Long amountCents, long baseCents, long quantity) {
        return switch (kind) {
            case PERCENT -> round(BigDecimal.valueOf(baseCents).multiply(BigDecimal.valueOf(basisPoints)), BigDecimal.valueOf(10_000));
            case FIXED -> round(BigDecimal.valueOf(amountCents).multiply(BigDecimal.valueOf(quantity)), BigDecimal.valueOf(ONE));
            case NONE -> 0;
        };
    }

    /** The share of an earned amount that a partial return takes back. */
    public static long share(long earned, long part, long whole) {
        if (whole <= 0) {
            return 0;
        }
        return round(BigDecimal.valueOf(earned).multiply(BigDecimal.valueOf(part)), BigDecimal.valueOf(whole));
    }

    private static long round(BigDecimal value, BigDecimal divisor) {
        return value.divide(divisor, 0, RoundingMode.HALF_UP).longValueExact();
    }

    private static IllegalArgumentException invalid() {
        return new IllegalArgumentException("A percentage must be above 0 and up to 100, with at most two decimals");
    }
}
