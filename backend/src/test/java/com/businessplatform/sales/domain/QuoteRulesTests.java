package com.businessplatform.sales.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.businessplatform.sales.domain.QuoteModels.QuoteStatus;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class QuoteRulesTests {

    private static final LocalDate TODAY = LocalDate.of(2026, 11, 26);

    @Test
    void openPastValidUntilIsExpired() {
        assertThat(QuoteRules.status("OPEN", TODAY.minusDays(1), TODAY)).isEqualTo(QuoteStatus.EXPIRED);
        assertThat(QuoteRules.status("OPEN", TODAY, TODAY)).isEqualTo(QuoteStatus.OPEN);
        assertThat(QuoteRules.status("VOIDED", TODAY.minusDays(9), TODAY)).isEqualTo(QuoteStatus.VOIDED);
        assertThat(QuoteRules.status("CONVERTED", TODAY.minusDays(9), TODAY)).isEqualTo(QuoteStatus.CONVERTED);
    }

    @Test
    void convertingUsesLowerOfQuotedAndToday() {
        assertThat(QuoteRules.priceOnConversion(450, 500, false)).isEqualTo(450);
        assertThat(QuoteRules.priceOnConversion(450, 420, false)).isEqualTo(420);
    }

    @Test
    void expiredUsesToday() {
        assertThat(QuoteRules.priceOnConversion(450, 500, true)).isEqualTo(500);
    }

    @Test
    void codeHasSixDigits() {
        assertThat(QuoteRules.code(1)).isEqualTo("P-000001");
    }
}
