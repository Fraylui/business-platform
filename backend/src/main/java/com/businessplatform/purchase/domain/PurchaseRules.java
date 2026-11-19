package com.businessplatform.purchase.domain;

import com.businessplatform.common.DomainException;
import com.businessplatform.common.DomainException.Kind;
import com.businessplatform.purchase.domain.PurchaseModels.DocumentDraft;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Locale;
import java.util.regex.Pattern;

/** The arithmetic and checks of a purchase, kept apart so they can be proven without a database. */
public final class PurchaseRules {

    /** The general IGV rate in Peru, 18 %, as basis points. Validated with the accountant before the pilot. */
    private static final long IGV_BASIS_POINTS = 1_800;
    private static final long WHOLE = 10_000;
    private static final Pattern SERIES = Pattern.compile("^[A-Z0-9]{1,4}$");
    private static final Pattern NUMBER = Pattern.compile("^[0-9]{1,10}$");

    private PurchaseRules() {}

    /** The IGV included in a total, rounded to the nearest cent: S/ 118.00 carries S/ 18.00. */
    public static long includedTax(long totalCents) {
        return BigDecimal.valueOf(totalCents)
                .multiply(BigDecimal.valueOf(IGV_BASIS_POINTS))
                .divide(BigDecimal.valueOf(WHOLE + IGV_BASIS_POINTS), 0, RoundingMode.HALF_UP)
                .longValueExact();
    }

    /** Series in capitals and number without spaces, or no document at all. */
    public static DocumentDraft cleanDocument(DocumentDraft document) {
        if (document == null || document.type() == null) {
            if (document != null && (present(document.series()) || present(document.number()))) {
                throw invalidDocument();
            }
            return null;
        }
        var number = document.number() == null ? "" : document.number().replaceAll("\\s+", "");
        var series = document.series() == null ? "" : document.series().replaceAll("\\s+", "").toUpperCase(Locale.ROOT);
        if (!NUMBER.matcher(number).matches() || (!series.isEmpty() && !SERIES.matcher(series).matches())) {
            throw invalidDocument();
        }
        return new DocumentDraft(document.type(), series.isEmpty() ? null : series, number);
    }

    /** Internal control code of a purchase. */
    public static String code(long number) {
        return "CP-%08d".formatted(number);
    }

    private static boolean present(String value) {
        return value != null && !value.isBlank();
    }

    private static DomainException invalidDocument() {
        return new DomainException(Kind.UNPROCESSABLE, "INVALID_DOCUMENT", "Revisa el tipo, la serie y el número del comprobante.");
    }
}
