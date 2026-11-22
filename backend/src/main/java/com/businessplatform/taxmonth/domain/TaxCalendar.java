package com.businessplatform.taxmonth.domain;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Map;
import java.util.Optional;

/**
 * SUNAT's yearly schedule of monthly returns: for each period, the due day by the last digit of the RUC. A year SUNAT
 * has not published yet simply has no dates; nothing is guessed.
 */
public record TaxCalendar(Map<YearMonth, Map<String, LocalDate>> periods) {

    public TaxCalendar {
        periods = Map.copyOf(periods);
    }

    public Optional<LocalDate> dueDate(YearMonth period, String ruc) {
        if (ruc == null || ruc.isEmpty() || !Character.isDigit(ruc.charAt(ruc.length() - 1))) {
            return Optional.empty();
        }
        var digits = periods.get(period);
        return digits == null ? Optional.empty() : Optional.ofNullable(digits.get(ruc.substring(ruc.length() - 1)));
    }
}
