package com.businessplatform.sales.domain;

import com.businessplatform.common.DomainException;
import com.businessplatform.common.DomainException.Kind;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.RoundingMode;

/** The arithmetic of a sale, kept apart so it can be proven without a database. */
public final class SaleRules {

    private static final long ONE = 1_000;
    private static final long MAX_LINE_CENTS = 1_000_000_000_000L;

    private SaleRules() {}

    /** Converts presentations into the base unit that stock is counted in. */
    public static long baseQuantity(long quantity, long factor, boolean wholeUnitsOnly) {
        if (quantity <= 0 || (wholeUnitsOnly && quantity % ONE != 0)) {
            throw invalidQuantity();
        }
        var parts = BigInteger.valueOf(quantity).multiply(BigInteger.valueOf(factor)).divideAndRemainder(BigInteger.valueOf(ONE));
        if (parts[1].signum() != 0 || parts[0].bitLength() > 62) {
            throw invalidQuantity();
        }
        return parts[0].longValueExact();
    }

    /** A quarter kilo at S/ 3.50 rounds to the nearest cent. */
    /** How a line reads on an electronic receipt: the product, plus the variant and the pack when they add something. */
    public static String receiptDescription(String productName, String variantName, String presentationName, long factor) {
        var text = new StringBuilder(productName);
        if (variantName != null && !variantName.isBlank() && !"Única".equals(variantName)) {
            text.append(' ').append(variantName);
        }
        if (factor > 1 && presentationName != null && !presentationName.isBlank()) {
            text.append(" (").append(presentationName).append(')');
        }
        return text.toString();
    }

    public static long lineTotal(long unitPriceCents, long quantity) {
        var total = BigDecimal.valueOf(unitPriceCents).multiply(BigDecimal.valueOf(quantity)).divide(BigDecimal.valueOf(ONE), 0, RoundingMode.HALF_UP);
        if (total.compareTo(BigDecimal.valueOf(MAX_LINE_CENTS)) > 0) {
            throw invalidQuantity();
        }
        return total.longValueExact();
    }

    /** Rounded up, so a role's limit can never be passed by a fraction. */
    public static long discountPercent(long listPriceCents, long unitPriceCents) {
        if (listPriceCents == 0) {
            return 0;
        }
        return Math.ceilDiv(Math.multiplyExact(listPriceCents - unitPriceCents, 100L), listPriceCents);
    }

    /** Internal control code. It must never look like a tax receipt series. */
    public static String code(long number) {
        return "CI-%08d".formatted(number);
    }

    private static DomainException invalidQuantity() {
        return new DomainException(Kind.UNPROCESSABLE, "INVALID_QUANTITY", "Revisa la cantidad de este producto.");
    }
}
