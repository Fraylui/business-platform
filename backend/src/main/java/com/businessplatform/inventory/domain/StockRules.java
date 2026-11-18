package com.businessplatform.inventory.domain;

import com.businessplatform.common.DomainException;
import com.businessplatform.common.DomainException.Kind;
import java.math.BigInteger;
import java.math.RoundingMode;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.regex.Pattern;

/** The arithmetic of stock: value follows quantity, and no cent is created or lost. */
public final class StockRules {

    private static final Pattern IMEI = Pattern.compile("^[0-9]{15}$");

    private StockRules() {}

    /** The share of a total that belongs to a part, giving the remainder to the last part. */
    public static long share(long total, long part, long whole) {
        if (part == whole) {
            return total;
        }
        var exact = BigInteger.valueOf(total).multiply(BigInteger.valueOf(part));
        return new BigDecimal(exact).divide(BigDecimal.valueOf(whole), 0, RoundingMode.HALF_UP).longValueExact();
    }

    /** IMEI numbers carry a check digit, which catches most typing mistakes. */
    public static boolean validImei(String imei) {
        if (!IMEI.matcher(imei).matches()) {
            return false;
        }
        var sum = 0;
        for (var index = 0; index < imei.length(); index++) {
            var digit = imei.charAt(imei.length() - 1 - index) - '0';
            if (index % 2 == 1) {
                digit *= 2;
                digit = digit > 9 ? digit - 9 : digit;
            }
            sum += digit;
        }
        return sum % 10 == 0;
    }

    /** Many small shops only have the expiry date, so that date can identify the lot. */
    public static String lotCode(String typedCode, LocalDate expiresOn) {
        if (typedCode != null && !typedCode.isBlank()) {
            return typedCode.strip().toUpperCase(java.util.Locale.ROOT);
        }
        if (expiresOn == null) {
            throw new DomainException(Kind.UNPROCESSABLE, "LOT_REQUIRED", "Escribe el lote o la fecha de vencimiento.");
        }
        return "VENCE-" + expiresOn;
    }
}
