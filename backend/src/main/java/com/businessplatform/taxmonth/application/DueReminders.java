package com.businessplatform.taxmonth.application;

import com.businessplatform.alert.OwnerNotices;
import com.businessplatform.taxmonth.application.port.TaxMonthStore;
import com.businessplatform.taxmonth.domain.TaxCalendar;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.stereotype.Service;

/**
 * Reminds owners with a RUC that last month's return is due: three days before and on the day. Run once a day, so each
 * reminder goes out once; a business without a RUC, or a year SUNAT has not published, gets nothing.
 */
@Service
public class DueReminders {

    static final int DAYS_BEFORE = 3;
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("EEEE d 'de' MMMM", Locale.forLanguageTag("es-PE"));
    private static final DateTimeFormatter MONTH = DateTimeFormatter.ofPattern("MMMM", Locale.forLanguageTag("es-PE"));

    private final TaxMonthStore store;
    private final Supplier<TaxCalendar> calendar;
    private final OwnerNotices notices;
    private final Clock clock;

    public DueReminders(TaxMonthStore store, Supplier<TaxCalendar> calendar, OwnerNotices notices, Clock clock) {
        this.store = store;
        this.calendar = calendar;
        this.notices = notices;
        this.clock = clock;
    }

    public record Reminder(String title, String body) {}

    /** What to tell this business today, if anything. */
    public Optional<Reminder> reminderFor(UUID businessId) {
        var profile = store.profile(businessId);
        if ("NONE".equals(profile.regime())) {
            return Optional.empty();
        }
        var today = LocalDate.now(clock.withZone(TaxMonthUseCases.LIMA));
        var period = YearMonth.from(today).minusMonths(1);
        return calendar.get().dueDate(period, profile.ruc()).flatMap(due -> {
            var days = ChronoUnit.DAYS.between(today, due);
            var month = period.format(MONTH);
            if (days == 0) {
                return Optional.of(new Reminder("Hoy vence tu declaración", "Hoy vence la declaración de %s ante SUNAT. Revisa tu mes y avísale a tu contador.".formatted(month)));
            }
            if (days == DAYS_BEFORE) {
                return Optional.of(new Reminder("Tu declaración vence en 3 días",
                        "La declaración de %s vence el %s. Revisa tu mes con SUNAT.".formatted(month, due.format(DAY))));
            }
            return Optional.empty();
        });
    }

    public void remind(UUID businessId) {
        reminderFor(businessId).ifPresent(reminder -> notices.tellOwners(businessId, reminder.title(), reminder.body(), "/mi-mes-sunat"));
    }
}
