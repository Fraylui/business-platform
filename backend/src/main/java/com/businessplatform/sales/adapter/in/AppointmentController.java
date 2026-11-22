package com.businessplatform.sales.adapter.in;

import com.businessplatform.idempotency.IdempotencyGuard;
import com.businessplatform.identity.AuthenticatedPerson;
import com.businessplatform.sales.adapter.in.SalesController.SalePaymentRequest;
import com.businessplatform.sales.application.AppointmentUseCases;
import com.businessplatform.sales.domain.AppointmentModels.AgendaDay;
import com.businessplatform.sales.domain.AppointmentModels.AppointmentRequest;
import com.businessplatform.sales.domain.AppointmentModels.AppointmentSettings;
import com.businessplatform.sales.domain.AppointmentModels.AppointmentStatusRequest;
import com.businessplatform.sales.domain.AppointmentModels.AppointmentView;
import com.businessplatform.sales.domain.AppointmentModels.RescheduleRequest;
import com.businessplatform.sales.domain.SaleModels.SalePayment;
import com.businessplatform.team.BusinessAccess;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** The agenda of a branch. Booking and charging may carry an Idempotency-Key, so a repeated tap does not book or charge twice. */
@RestController
@RequestMapping("/api/v1/businesses/{businessId}")
class AppointmentController {

    private final BusinessAccess access;
    private final AppointmentUseCases appointments;
    private final IdempotencyGuard idempotency;

    AppointmentController(BusinessAccess access, AppointmentUseCases appointments, IdempotencyGuard idempotency) {
        this.access = access;
        this.appointments = appointments;
        this.idempotency = idempotency;
    }

    record AppointmentChargeRequest(@NotNull @Valid SalePaymentRequest payment) {}

    @GetMapping("/branches/{branchId}/appointments")
    AgendaDay day(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @PathVariable UUID branchId,
                  @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate day) {
        return appointments.day(access.enter(person, businessId), branchId, day);
    }

    @GetMapping("/branches/{branchId}/appointments/free")
    List<LocalTime> free(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @PathVariable UUID branchId,
                         @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate day, @RequestParam(required = false) UUID staffId,
                         @RequestParam List<UUID> serviceIds) {
        return appointments.freeSlots(access.enter(person, businessId), branchId, day, staffId, serviceIds);
    }

    @PostMapping("/branches/{branchId}/appointments")
    @ResponseStatus(HttpStatus.CREATED)
    AppointmentView book(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @PathVariable UUID branchId,
                         @RequestHeader(name = "Idempotency-Key", required = false) String key, @RequestBody AppointmentRequest request) {
        var context = access.enter(person, businessId);
        return idempotency.run(businessId, person.personId(), key, "appointments.book." + branchId, request, AppointmentView.class,
                () -> appointments.book(context, branchId, request));
    }

    @GetMapping("/appointments/{appointmentId}")
    AppointmentView detail(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @PathVariable UUID appointmentId) {
        return appointments.detail(access.enter(person, businessId), appointmentId);
    }

    @PutMapping("/appointments/{appointmentId}")
    AppointmentView reschedule(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @PathVariable UUID appointmentId,
                               @RequestBody RescheduleRequest request) {
        return appointments.reschedule(access.enter(person, businessId), appointmentId, request);
    }

    @PostMapping("/appointments/{appointmentId}/status")
    AppointmentView status(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @PathVariable UUID appointmentId,
                           @RequestBody AppointmentStatusRequest request) {
        return appointments.setStatus(access.enter(person, businessId), appointmentId, request);
    }

    @PostMapping("/appointments/{appointmentId}/charge")
    @ResponseStatus(HttpStatus.CREATED)
    AppointmentView charge(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @PathVariable UUID appointmentId,
                           @RequestHeader(name = "Idempotency-Key", required = false) String key, @Valid @RequestBody AppointmentChargeRequest request) {
        var context = access.enter(person, businessId);
        var payment = request.payment();
        return idempotency.run(businessId, person.personId(), key, "appointments.charge." + appointmentId, request, AppointmentView.class,
                () -> appointments.charge(context, appointmentId,
                        new SalePayment(payment.method(), payment.tenderedCents(), Boolean.TRUE.equals(payment.walletConfirmed()))));
    }

    @GetMapping("/appointment-settings")
    AppointmentSettings settings(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId) {
        return appointments.settings(access.enter(person, businessId));
    }

    @PutMapping("/appointment-settings")
    AppointmentSettings saveSettings(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId,
                                     @RequestBody AppointmentSettings settings) {
        return appointments.saveSettings(access.enter(person, businessId), settings);
    }
}
