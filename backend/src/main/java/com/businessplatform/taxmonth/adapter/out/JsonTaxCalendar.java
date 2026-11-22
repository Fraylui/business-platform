package com.businessplatform.taxmonth.adapter.out;

import com.businessplatform.taxmonth.domain.TaxCalendar;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * SUNAT's schedules, one JSON file per year ({@code tax-calendar/2026.json}). A new year is a new file, read at start;
 * a malformed file stops the start instead of showing a wrong due date.
 */
@Component
class JsonTaxCalendar implements Supplier<TaxCalendar> {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private final TaxCalendar calendar;

    JsonTaxCalendar(@Value("${platform.tax-calendar.location:classpath:tax-calendar/*.json}") String location) {
        var periods = new HashMap<YearMonth, Map<String, LocalDate>>();
        try {
            for (var resource : new PathMatchingResourcePatternResolver().getResources(location)) {
                try (var in = resource.getInputStream()) {
                    JsonNode root = JSON.readTree(in);
                    for (var period : root.get("periods").properties()) {
                        var dates = new HashMap<String, LocalDate>();
                        for (var digit : period.getValue().properties()) {
                            dates.put(digit.getKey(), LocalDate.parse(digit.getValue().asString()));
                        }
                        periods.put(YearMonth.parse(period.getKey()), Map.copyOf(dates));
                    }
                }
            }
        } catch (IOException exception) {
            throw new UncheckedIOException("The tax calendars could not be read", exception);
        }
        this.calendar = new TaxCalendar(periods);
    }

    @Override
    public TaxCalendar get() {
        return calendar;
    }
}
