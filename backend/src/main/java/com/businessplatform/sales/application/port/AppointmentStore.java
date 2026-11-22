package com.businessplatform.sales.application.port;

import com.businessplatform.sales.domain.AppointmentModels.AppointmentView;
import com.businessplatform.sales.domain.AppointmentModels.Professional;
import com.businessplatform.sales.domain.AppointmentModels.ServiceMinutes;
import com.businessplatform.sales.domain.AppointmentRules.Busy;
import com.businessplatform.sales.domain.AppointmentRules.Hours;
import com.businessplatform.sales.domain.AppointmentRules.Status;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Appointments of one business. Times go in and out as Lima local times. */
public interface AppointmentStore {

    boolean enabled(UUID businessId);

    Hours hours(UUID businessId);

    void saveHours(UUID businessId, Hours hours);

    /** Every active service with how long it takes. */
    List<ServiceMinutes> services(UUID businessId);

    void saveDurations(UUID businessId, Map<UUID, Integer> minutesByService);

    /** An active service ready to book: its default presentation, length and price today. */
    record ServiceOption(UUID productId, UUID presentationId, String name, int minutes, long priceCents) {}

    List<ServiceOption> serviceOptions(UUID businessId, List<UUID> productIds);

    List<Professional> professionals(UUID businessId);

    record CustomerContact(String name, String phone) {}

    Optional<CustomerContact> customer(UUID businessId, UUID customerId);

    /** Serializes bookings of one professional on one day, until the transaction ends. */
    void lockAgenda(UUID businessId, UUID staffId, LocalDate day);

    /** Times the professional is taken between {@code from} and {@code until}, except one appointment being moved. */
    List<Busy> busy(UUID businessId, UUID staffId, LocalDateTime from, LocalDateTime until, UUID except);

    record NewAppointment(UUID id, UUID branchId, UUID staffId, UUID customerId, String customerName, String customerPhone,
                          LocalDateTime startsAt, LocalDateTime endsAt, String note, List<ServiceOption> services, UUID createdBy) {}

    void insert(UUID businessId, NewAppointment appointment);

    record Locked(UUID id, int version, UUID branchId, UUID staffId, Status status, LocalDateTime startsAt, LocalDateTime endsAt) {}

    Optional<Locked> lock(UUID businessId, UUID appointmentId);

    void reschedule(UUID businessId, UUID appointmentId, UUID staffId, LocalDateTime startsAt, LocalDateTime endsAt);

    void setStatus(UUID businessId, UUID appointmentId, Status status, String note, UUID saleId);

    Optional<AppointmentView> find(UUID businessId, UUID appointmentId);

    List<AppointmentView> day(UUID businessId, UUID branchId, LocalDate day);
}
