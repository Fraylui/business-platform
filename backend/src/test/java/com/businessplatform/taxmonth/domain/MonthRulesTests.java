package com.businessplatform.taxmonth.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.businessplatform.taxmonth.domain.MonthRules.NrusCategory;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Map;
import org.junit.jupiter.api.Test;

class MonthRulesTests {

    @Test
    void theIgvIsWhatWasChargedMinusWhatWasPaid() {
        assertThat(MonthRules.igvBalance(18_000, 5_000)).isEqualTo(13_000);
        assertThat(MonthRules.igvBalance(3_000, 5_000)).isEqualTo(-2_000);
    }

    @Test
    void theIncomeAdvanceFollowsTheRegime() {
        assertThat(MonthRules.incomeAdvance("RMT", 1_000_000, 5_000_000).cents()).isEqualTo(10_000);
        // Past 300 UIT in the year, the MYPE rate rises to 1.5 %.
        assertThat(MonthRules.incomeAdvance("RMT", 1_000_000, 300 * MonthRules.UIT_CENTS + 1).rateBasisPoints()).isEqualTo(150);
        assertThat(MonthRules.incomeAdvance("RER", 1_000_000, 0).cents()).isEqualTo(15_000);
        assertThat(MonthRules.incomeAdvance("GENERAL", 1_000_000, 0).confirmWithAccountant()).isTrue();
        assertThat(MonthRules.incomeAdvance("NRUS", 1_000_000, 0).cents()).isZero();
        assertThat(MonthRules.incomeAdvance("NONE", 1_000_000, 0).cents()).isZero();
    }

    @Test
    void theNuevoRusCategoryUsesTheLargerOfIncomeAndPurchases() {
        assertThat(MonthRules.nrusCategory(400_000, 450_000)).isEqualTo(NrusCategory.ONE);
        assertThat(MonthRules.nrusCategory(400_000, 600_000)).isEqualTo(NrusCategory.TWO);
        assertThat(MonthRules.nrusCategory(800_001, 0)).isEqualTo(NrusCategory.OVER);
        assertThat(MonthRules.nrusFee(NrusCategory.ONE)).isEqualTo(2_000);
        assertThat(MonthRules.nrusFee(NrusCategory.TWO)).isEqualTo(5_000);
        assertThat(MonthRules.nrusFee(NrusCategory.OVER)).isZero();
        assertThat(MonthRules.near(640_000, 800_000)).isTrue();
        assertThat(MonthRules.near(639_999, 800_000)).isFalse();
    }

    @Test
    void theDueDateComesFromTheLastDigitOfTheRuc() {
        var calendar = new TaxCalendar(Map.of(YearMonth.of(2026, 10), Map.of("0", LocalDate.of(2026, 11, 16), "3", LocalDate.of(2026, 11, 18))));
        assertThat(calendar.dueDate(YearMonth.of(2026, 10), "20100070970")).contains(LocalDate.of(2026, 11, 16));
        assertThat(calendar.dueDate(YearMonth.of(2026, 10), "10467793543")).contains(LocalDate.of(2026, 11, 18));
        // A year SUNAT has not published, or no RUC at all: no date is invented.
        assertThat(calendar.dueDate(YearMonth.of(2027, 1), "20100070970")).isEmpty();
        assertThat(calendar.dueDate(YearMonth.of(2026, 10), null)).isEmpty();
    }
}
