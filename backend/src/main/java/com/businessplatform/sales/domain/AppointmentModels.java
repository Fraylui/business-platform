package com.businessplatform.sales.domain;

import com.businessplatform.sales.domain.AppointmentRules.Status;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

/** What the agenda shows and receives. Times are the business's local time in Lima. */
public final class AppointmentModels {

    private AppointmentModels() {
    }

    public record ServiceMinutes(UUID productId, String name, int minutes) {}

    public record AppointmentSettings(LocalTime opensAt, LocalTime closesAt, List<Integer> closedDays, int slotMinutes, List<ServiceMinutes> services) {}

    public record AppointmentRequest(UUID customerId, String customerName, String customerPhone, UUID staffId, LocalDateTime startsAt,
                                     List<UUID> serviceIds, String note) {}

    public record RescheduleRequest(UUID staffId, LocalDateTime startsAt, Integer version) {}

    public record AppointmentStatusRequest(Status status, String note) {}

    public record Professional(UUID personId, String name) {}

    public record BookedService(UUID productId, String name, int minutes, long priceCents) {}

    public record AppointmentView(UUID id, int version, UUID branchId, UUID staffId, String staffName, UUID customerId, String customerName,
                                  String customerPhone, LocalDateTime startsAt, LocalDateTime endsAt, Status status, String statusNote, String note,
                                  List<BookedService> services, long totalCents, int earlierNoShows, UUID saleId, String saleCode) {}

    public record AgendaDay(LocalDate day, boolean open, LocalTime opensAt, LocalTime closesAt, int slotMinutes, List<Professional> professionals,
                            List<AppointmentView> appointments) {}
}
