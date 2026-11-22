package com.businessplatform.sales.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.businessplatform.sales.domain.AppointmentRules.Busy;
import com.businessplatform.sales.domain.AppointmentRules.Hours;
import com.businessplatform.sales.domain.AppointmentRules.Status;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class AppointmentRulesTests {

    // Closed on Sundays, open 09:00 to 13:00, every 30 minutes.
    private static final Hours HOURS = new Hours(LocalTime.of(9, 0), LocalTime.of(13, 0), Set.of(7), 30);
    private static final LocalDate MONDAY = LocalDate.of(2026, 11, 23);
    private static final LocalDateTime BEFORE = MONDAY.minusDays(1).atTime(18, 0);

    @Test
    void anAppointmentFitsInsideTheHoursOnTheGrid() {
        AppointmentRules.requireBookable(HOURS, MONDAY.atTime(12, 30), 30, BEFORE);
        assertThatThrownBy(() -> AppointmentRules.requireBookable(HOURS, MONDAY.atTime(12, 30), 45, BEFORE)).hasMessageContaining("horario");
        assertThatThrownBy(() -> AppointmentRules.requireBookable(HOURS, MONDAY.atTime(8, 30), 30, BEFORE)).hasMessageContaining("horario");
        assertThatThrownBy(() -> AppointmentRules.requireBookable(HOURS, MONDAY.atTime(9, 10), 30, BEFORE)).hasMessageContaining("cada 30");
        assertThatThrownBy(() -> AppointmentRules.requireBookable(HOURS, MONDAY.plusDays(6).atTime(10, 0), 30, BEFORE)).hasMessageContaining("no atiende");
        assertThatThrownBy(() -> AppointmentRules.requireBookable(HOURS, MONDAY.atTime(9, 0), 30, MONDAY.atTime(11, 0))).hasMessageContaining("ya pasó");
        assertThatThrownBy(() -> AppointmentRules.requireBookable(HOURS, MONDAY.atTime(9, 0), 0, BEFORE)).hasMessageContaining("durar");
    }

    @Test
    void freeSlotsSkipWhatIsTakenAndWhatHasPassed() {
        var busy = List.of(new Busy(MONDAY.atTime(10, 0), MONDAY.atTime(11, 0)));
        assertThat(AppointmentRules.freeSlots(HOURS, MONDAY, 60, busy, BEFORE))
                .containsExactly(LocalTime.of(9, 0), LocalTime.of(11, 0), LocalTime.of(11, 30), LocalTime.of(12, 0));
        assertThat(AppointmentRules.freeSlots(HOURS, MONDAY, 30, List.of(), MONDAY.atTime(12, 10))).containsExactly(LocalTime.of(12, 30));
        assertThat(AppointmentRules.freeSlots(HOURS, MONDAY.plusDays(6), 30, List.of(), BEFORE)).isEmpty();
        assertThat(AppointmentRules.clashes(busy, MONDAY.atTime(9, 30), 30)).isFalse();
        assertThat(AppointmentRules.clashes(busy, MONDAY.atTime(10, 30), 60)).isTrue();
    }

    @Test
    void theStatusOnlyMovesForward() {
        assertThat(Status.BOOKED.canMoveTo(Status.NO_SHOW)).isTrue();
        assertThat(Status.ARRIVED.canMoveTo(Status.CHARGED)).isTrue();
        assertThat(Status.ARRIVED.canMoveTo(Status.NO_SHOW)).isFalse();
        assertThat(Status.CHARGED.canMoveTo(Status.CANCELLED)).isFalse();
        assertThat(Status.NO_SHOW.open()).isFalse();
        assertThat(Status.ARRIVED.open()).isTrue();
    }
}
