package com.businessplatform.taxmonth.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.businessplatform.taxmonth.application.port.TaxMonthStore;
import com.businessplatform.taxmonth.domain.TaxCalendar;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class DueRemindersTests {

    private static final TaxCalendar CALENDAR = new TaxCalendar(Map.of(YearMonth.of(2026, 10), Map.of("0", LocalDate.of(2026, 11, 16))));
    private final List<String> told = new ArrayList<>();

    private DueReminders on(String day, String regime, String ruc) {
        var clock = Clock.fixed(Instant.parse(day + "T14:00:00Z"), ZoneOffset.UTC);
        TaxMonthStore store = new TaxMonthStore() {
            @Override
            public Profile profile(UUID businessId) {
                return new Profile(regime, ruc, "GENERAL");
            }

            @Override
            public List<SalesGroup> sales(UUID businessId, Instant from, Instant until) {
                return List.of();
            }

            @Override
            public long netSalesTotal(UUID businessId, Instant from, Instant until) {
                return 0;
            }

            @Override
            public Purchases purchases(UUID businessId, LocalDate from, LocalDate until) {
                return new Purchases(0, 0);
            }

            @Override
            public List<CashPurchase> cashPurchases(UUID businessId, LocalDate from, LocalDate until, long thresholdCents) {
                return List.of();
            }

            @Override
            public boolean sunatCheckEnabled(UUID businessId) {
                return false;
            }

            @Override
            public List<com.businessplatform.taxmonth.domain.SunatComparison.RecordedReceipt> purchaseReceipts(UUID businessId, LocalDate from, LocalDate until) {
                return List.of();
            }

            @Override
            public List<com.businessplatform.taxmonth.domain.SunatComparison.RecordedReceipt> issuedReceipts(UUID businessId, LocalDate from, LocalDate until) {
                return List.of();
            }
        };
        return new DueReminders(store, () -> CALENDAR, (businessId, title, body, url) -> told.add(title + " | " + body + " | " + url), clock);
    }

    @Test
    void remindsThreeDaysBeforeAndOnTheDay() {
        on("2026-11-13", "RMT", "20100070970").remind(UUID.randomUUID());
        on("2026-11-16", "RMT", "20100070970").remind(UUID.randomUUID());
        assertThat(told).containsExactly(
                "Tu declaración vence en 3 días | La declaración de octubre vence el lunes 16 de noviembre. Revisa tu mes con SUNAT. | /mi-mes-sunat",
                "Hoy vence tu declaración | Hoy vence la declaración de octubre ante SUNAT. Revisa tu mes y avísale a tu contador. | /mi-mes-sunat");
    }

    @Test
    void staysQuietOtherDaysWithoutRucOrWithoutAPublishedDate() {
        on("2026-11-14", "RMT", "20100070970").remind(UUID.randomUUID());
        on("2026-11-13", "NONE", null).remind(UUID.randomUUID());
        on("2026-12-14", "RMT", "20100070970").remind(UUID.randomUUID());
        assertThat(told).isEmpty();
    }
}
