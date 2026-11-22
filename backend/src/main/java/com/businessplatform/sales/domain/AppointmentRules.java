package com.businessplatform.sales.domain;

import com.businessplatform.common.DomainException;
import com.businessplatform.common.DomainException.Kind;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** When an appointment may be booked, how its status moves, and which slots are still free. Pure rules. */
public final class AppointmentRules {

    public static final int DEFAULT_MINUTES = 30;
    public static final int MAX_SERVICES = 10;

    private AppointmentRules() {
    }

    public enum Status {
        BOOKED, ARRIVED, CHARGED, NO_SHOW, CANCELLED;

        public boolean open() {
            return this == BOOKED || this == ARRIVED;
        }

        /** Booked becomes arrived, charged, a no-show or cancelled; once arrived it is only charged or cancelled. */
        public boolean canMoveTo(Status next) {
            return switch (this) {
                case BOOKED -> next == ARRIVED || next == CHARGED || next == NO_SHOW || next == CANCELLED;
                case ARRIVED -> next == CHARGED || next == CANCELLED;
                default -> false;
            };
        }
    }

    /** Days are ISO weekdays, 1 Monday to 7 Sunday. */
    public record Hours(LocalTime opens, LocalTime closes, Set<Integer> closedDays, int slotMinutes) {

        public boolean openOn(LocalDate day) {
            return !closedDays.contains(day.getDayOfWeek().getValue());
        }
    }

    /** A time already taken, as local date-times of the business. */
    public record Busy(LocalDateTime starts, LocalDateTime ends) {

        boolean overlaps(LocalDateTime from, LocalDateTime until) {
            return starts.isBefore(until) && from.isBefore(ends);
        }
    }

    /** Refuses a time in the past, on a closed day, outside the hours or off the slot grid. */
    public static void requireBookable(Hours hours, LocalDateTime starts, int minutes, LocalDateTime now) {
        if (minutes <= 0 || minutes > 12 * 60) {
            throw invalid("INVALID_DURATION", "La cita debe durar entre 5 minutos y 12 horas.");
        }
        if (starts.isBefore(now.withSecond(0).withNano(0).minusMinutes(hours.slotMinutes()))) {
            throw invalid("PAST_TIME", "Esa hora ya pasó.");
        }
        if (!hours.openOn(starts.toLocalDate())) {
            throw invalid("CLOSED_DAY", "Ese día el negocio no atiende.");
        }
        var ends = starts.plusMinutes(minutes);
        if (starts.toLocalTime().isBefore(hours.opens()) || ends.toLocalDate().isAfter(starts.toLocalDate())
                || ends.toLocalTime().isAfter(hours.closes())) {
            throw invalid("OUTSIDE_HOURS", "La cita debe empezar y terminar dentro del horario: de %s a %s.".formatted(hours.opens(), hours.closes()));
        }
        var fromOpening = Duration.between(hours.opens(), starts.toLocalTime()).toMinutes();
        if (fromOpening % hours.slotMinutes() != 0 || starts.getSecond() != 0) {
            throw invalid("OFF_SLOT", "Elige una hora de la agenda, cada %d minutos.".formatted(hours.slotMinutes()));
        }
    }

    /** True when the time clashes with one the professional already has. */
    public static boolean clashes(List<Busy> busy, LocalDateTime starts, int minutes) {
        var ends = starts.plusMinutes(minutes);
        return busy.stream().anyMatch(taken -> taken.overlaps(starts, ends));
    }

    /** Every start time on the day where an appointment of that length fits, not in the past and not clashing. */
    public static List<LocalTime> freeSlots(Hours hours, LocalDate day, int minutes, List<Busy> busy, LocalDateTime now) {
        var free = new ArrayList<LocalTime>();
        if (!hours.openOn(day)) {
            return free;
        }
        for (var start = day.atTime(hours.opens()); !start.plusMinutes(minutes).isAfter(day.atTime(hours.closes()));
                start = start.plusMinutes(hours.slotMinutes())) {
            if (!start.isBefore(now) && !clashes(busy, start, minutes)) {
                free.add(start.toLocalTime());
            }
        }
        return free;
    }

    public static DomainException invalid(String code, String message) {
        return new DomainException(Kind.INVALID, code, message);
    }
}
