package com.businessplatform.taxmonth.adapter.out;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.YearMonth;
import org.junit.jupiter.api.Test;

/** The 2026 schedule as SUNAT published it, checked against a few rows of the official page. */
class JsonTaxCalendarTests {

    private final JsonTaxCalendar calendar = new JsonTaxCalendar("classpath:tax-calendar/*.json");

    @Test
    void readsTheOfficialSchedule() {
        var schedule = calendar.get();
        assertThat(schedule.dueDate(YearMonth.of(2026, 1), "20000000000")).contains(LocalDate.of(2026, 2, 16));
        assertThat(schedule.dueDate(YearMonth.of(2026, 10), "10467793549")).contains(LocalDate.of(2026, 11, 23));
        assertThat(schedule.dueDate(YearMonth.of(2026, 11), "20100070971")).contains(LocalDate.of(2026, 12, 18));
        // December is declared in January of the next year.
        assertThat(schedule.dueDate(YearMonth.of(2026, 12), "20100070970")).contains(LocalDate.of(2027, 1, 18));
        for (var month = 1; month <= 12; month++) {
            for (var digit = 0; digit <= 9; digit++) {
                assertThat(schedule.dueDate(YearMonth.of(2026, month), "2010007097" + digit)).as("2026-%d digit %d", month, digit).isPresent();
            }
        }
    }
}
