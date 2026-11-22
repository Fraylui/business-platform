package com.businessplatform.backoffice.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.businessplatform.backoffice.domain.SubscriptionStatus.Terms;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class SubscriptionStatusTests {

    private static final Terms TERMS = new Terms(15, 7);
    private static final LocalDate CREATED = LocalDate.of(2026, 11, 1);

    private static SubscriptionStatus on(String today, String paidUntil) {
        return SubscriptionStatus.of(LocalDate.parse(today), CREATED, paidUntil == null ? null : LocalDate.parse(paidUntil), false, TERMS);
    }

    @Test
    void aNewBusinessTriesThenFallsDueThroughGraceToOverdue() {
        assertThat(on("2026-11-16", null)).isEqualTo(SubscriptionStatus.TRIAL);
        assertThat(on("2026-11-17", null)).isEqualTo(SubscriptionStatus.GRACE);
        assertThat(on("2026-11-23", null)).isEqualTo(SubscriptionStatus.GRACE);
        assertThat(on("2026-11-24", null)).isEqualTo(SubscriptionStatus.OVERDUE);
    }

    @Test
    void aPayingBusinessIsRemindedFiveDaysBefore() {
        assertThat(on("2026-12-01", "2026-12-20")).isEqualTo(SubscriptionStatus.ACTIVE);
        assertThat(on("2026-12-15", "2026-12-20")).isEqualTo(SubscriptionStatus.DUE_SOON);
        assertThat(on("2026-12-20", "2026-12-20")).isEqualTo(SubscriptionStatus.DUE_SOON);
        assertThat(on("2026-12-21", "2026-12-20")).isEqualTo(SubscriptionStatus.GRACE);
    }

    @Test
    void aHoldWinsOverDates() {
        assertThat(SubscriptionStatus.of(LocalDate.of(2026, 12, 1), CREATED, LocalDate.of(2027, 1, 1), true, TERMS)).isEqualTo(SubscriptionStatus.SUSPENDED);
    }

    @Test
    void aPaymentExtendsFromTheLaterDate() {
        // Paid early: the month is added after what was already covered.
        assertThat(SubscriptionStatus.nextCover(LocalDate.of(2026, 12, 15), LocalDate.of(2026, 12, 20), 1)).isEqualTo(LocalDate.of(2027, 1, 20));
        // Paid late: the month counts from the payment.
        assertThat(SubscriptionStatus.nextCover(LocalDate.of(2026, 12, 28), LocalDate.of(2026, 12, 20), 1)).isEqualTo(LocalDate.of(2027, 1, 28));
        assertThat(SubscriptionStatus.nextCover(LocalDate.of(2026, 12, 28), null, 3)).isEqualTo(LocalDate.of(2027, 3, 28));
    }
}
