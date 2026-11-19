package com.businessplatform.alert.domain;

import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.List;
import java.util.Locale;

/** Each alert in the words a business owner uses, singular or plural as needed. */
public final class AlertTexts {

    private AlertTexts() {}

    public static String count(int count, String one, String many) {
        return count == 1 ? "1 " + one : count + " " + many;
    }

    /** Up to three names and how many more, so the line stays short. */
    public static String names(List<String> names, int total) {
        var shown = String.join(", ", names);
        return total > names.size() ? "%s y %d más".formatted(shown, total - names.size()) : shown;
    }

    public static String money(long cents) {
        var format = new DecimalFormat("#,##0.00", DecimalFormatSymbols.getInstance(Locale.US));
        return "S/ " + format.format(BigDecimal.valueOf(cents, 2));
    }
}
