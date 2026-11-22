package com.businessplatform.sales.application;

import com.businessplatform.common.DomainException;
import com.businessplatform.common.DomainException.Kind;
import com.businessplatform.sales.application.SaleUseCases.AgreedLine;
import com.businessplatform.sales.application.port.AppointmentStore;
import com.businessplatform.sales.application.port.AppointmentStore.Locked;
import com.businessplatform.sales.application.port.AppointmentStore.NewAppointment;
import com.businessplatform.sales.application.port.AppointmentStore.ServiceOption;
import com.businessplatform.sales.application.port.SaleStore;
import com.businessplatform.sales.domain.AppointmentModels.AgendaDay;
import com.businessplatform.sales.domain.AppointmentModels.AppointmentRequest;
import com.businessplatform.sales.domain.AppointmentModels.AppointmentSettings;
import com.businessplatform.sales.domain.AppointmentModels.AppointmentStatusRequest;
import com.businessplatform.sales.domain.AppointmentModels.AppointmentView;
import com.businessplatform.sales.domain.AppointmentModels.RescheduleRequest;
import com.businessplatform.sales.domain.AppointmentModels.ServiceMinutes;
import com.businessplatform.sales.domain.AppointmentRules;
import com.businessplatform.sales.domain.AppointmentRules.Hours;
import com.businessplatform.sales.domain.AppointmentRules.Status;
import com.businessplatform.sales.domain.SaleModels.LineRequest;
import com.businessplatform.sales.domain.SaleModels.SalePayment;
import com.businessplatform.team.AccessContext;
import com.businessplatform.team.Permission;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
 * The agenda: booking a customer with a professional, moving the booking, marking who came, and charging it as a
 * regular sale in the same transaction, with the professional as who served. Whoever sells at the branch runs it.
 */
@Service
public class AppointmentUseCases {

    static final ZoneId LIMA = ZoneId.of("America/Lima");
    private static final Set<Integer> SLOTS = Set.of(10, 15, 20, 30, 60);

    private final AppointmentStore store;
    private final SaleStore sales;
    private final SaleUseCases selling;
    private final Clock clock;

    public AppointmentUseCases(AppointmentStore store, SaleStore sales, SaleUseCases selling, Clock clock) {
        this.store = store;
        this.sales = sales;
        this.selling = selling;
        this.clock = clock;
    }

    public AgendaDay day(AccessContext context, UUID branchId, LocalDate day) {
        requireEnabled(context);
        requireSeller(context, branchId);
        var hours = store.hours(context.businessId());
        return new AgendaDay(day, hours.openOn(day), hours.opens(), hours.closes(), hours.slotMinutes(), store.professionals(context.businessId()),
                store.day(context.businessId(), branchId, day));
    }

    /** Start times still free for that professional and those services; with no professional, every slot in the hours. */
    public List<LocalTime> freeSlots(AccessContext context, UUID branchId, LocalDate day, UUID staffId, List<UUID> serviceIds) {
        requireEnabled(context);
        requireSeller(context, branchId);
        var minutes = minutes(services(context, serviceIds));
        var busy = staffId == null ? List.<AppointmentRules.Busy>of() : store.busy(context.businessId(), staffId, day.atStartOfDay(), day.plusDays(1).atStartOfDay(), null);
        return AppointmentRules.freeSlots(store.hours(context.businessId()), day, minutes, busy, now());
    }

    public AppointmentView book(AccessContext context, UUID branchId, AppointmentRequest request) {
        requireEnabled(context);
        requireSeller(context, branchId);
        var businessId = context.businessId();
        if (request.startsAt() == null) {
            throw AppointmentRules.invalid("INVALID_TIME", "Elige el día y la hora.");
        }
        var services = services(context, request.serviceIds());
        var minutes = minutes(services);
        var name = clean(request.customerName());
        var phone = clean(request.customerPhone());
        if (request.customerId() != null) {
            var customer = store.customer(businessId, request.customerId()).orElseThrow(() -> AppointmentRules.invalid("CUSTOMER_NOT_FOUND", "Ese cliente no existe."));
            name = customer.name();
            phone = phone != null ? phone : customer.phone();
        }
        if (name == null || name.length() > 120) {
            throw AppointmentRules.invalid("CUSTOMER_REQUIRED", "Escribe el nombre del cliente.");
        }
        if (phone != null && !phone.matches("9\\d{8}")) {
            throw AppointmentRules.invalid("INVALID_PHONE", "El celular debe tener 9 dígitos y empezar con 9.");
        }
        var note = clean(request.note());
        if (note != null && note.length() > 300) {
            throw AppointmentRules.invalid("INVALID_NOTE", "La nota es muy larga.");
        }
        var finalName = name;
        var finalPhone = phone;
        return sales.inTransaction(businessId, () -> {
            requireFree(context, request.staffId(), request.startsAt(), minutes, null);
            var id = UUID.randomUUID();
            store.insert(businessId, new NewAppointment(id, branchId, request.staffId(), request.customerId(), finalName, finalPhone, request.startsAt(),
                    request.startsAt().plusMinutes(minutes), note, services, context.personId()));
            return store.find(businessId, id).orElseThrow();
        });
    }

    public AppointmentView reschedule(AccessContext context, UUID appointmentId, RescheduleRequest request) {
        requireEnabled(context);
        if (request.startsAt() == null) {
            throw AppointmentRules.invalid("INVALID_TIME", "Elige el día y la hora.");
        }
        var businessId = context.businessId();
        return sales.inTransaction(businessId, () -> {
            var appointment = lockOpen(context, appointmentId);
            if (appointment.status() != Status.BOOKED) {
                throw new DomainException(Kind.CONFLICT, "APPOINTMENT_STARTED", "El cliente ya llegó: esta cita no se puede mover.");
            }
            if (request.version() != null && request.version() != appointment.version()) {
                throw new DomainException(Kind.CONFLICT, "APPOINTMENT_CHANGED", "Alguien cambió esta cita. Vuelve a abrirla.");
            }
            var minutes = (int) Duration.between(appointment.startsAt(), appointment.endsAt()).toMinutes();
            requireFree(context, request.staffId(), request.startsAt(), minutes, appointmentId);
            store.reschedule(businessId, appointmentId, request.staffId(), request.startsAt(), request.startsAt().plusMinutes(minutes));
            return store.find(businessId, appointmentId).orElseThrow();
        });
    }

    /** Arrived, no-show or cancelled. Charging has its own step, because it takes the money. */
    public AppointmentView setStatus(AccessContext context, UUID appointmentId, AppointmentStatusRequest request) {
        requireEnabled(context);
        if (request.status() == null || request.status() == Status.CHARGED || request.status() == Status.BOOKED) {
            throw AppointmentRules.invalid("INVALID_STATUS", "Elige si llegó, no vino o se canceló.");
        }
        var note = clean(request.note());
        if (note != null && note.length() > 200) {
            throw AppointmentRules.invalid("INVALID_NOTE", "El motivo es muy largo.");
        }
        var businessId = context.businessId();
        return sales.inTransaction(businessId, () -> {
            var appointment = lockOpen(context, appointmentId);
            if (!appointment.status().canMoveTo(request.status())) {
                throw new DomainException(Kind.CONFLICT, "INVALID_STATUS_CHANGE", "La cita ya no puede pasar a ese estado.");
            }
            store.setStatus(businessId, appointmentId, request.status(), note, null);
            return store.find(businessId, appointmentId).orElseThrow();
        });
    }

    /** Charges the booked services at today's price, with the professional as who served, and closes the appointment. */
    public AppointmentView charge(AccessContext context, UUID appointmentId, SalePayment payment) {
        requireEnabled(context);
        var businessId = context.businessId();
        return sales.inTransaction(businessId, () -> {
            var appointment = lockOpen(context, appointmentId);
            if (!appointment.status().canMoveTo(Status.CHARGED)) {
                throw new DomainException(Kind.CONFLICT, "INVALID_STATUS_CHANGE", "Esta cita ya no se puede cobrar.");
            }
            var view = store.find(businessId, appointmentId).orElseThrow();
            var options = store.serviceOptions(businessId, view.services().stream().map(service -> service.productId()).toList());
            if (options.size() != view.services().size()) {
                throw new DomainException(Kind.CONFLICT, "SERVICE_UNAVAILABLE", "Uno de los servicios ya no se ofrece. Cóbralo desde la caja.");
            }
            var lines = options.stream()
                    .map(option -> new LineRequest(option.productId(), null, option.presentationId(), 1_000, option.priceCents(), null, List.of(), false,
                            appointment.staffId(), null))
                    .toList();
            var agreed = selling.quote(context, appointment.branchId(), lines).stream()
                    .map(line -> new AgreedLine(line.productId(), line.variantId(), line.presentationId(), line.quantity(), line.listPriceCents(),
                            line.unitPriceCents(), line.serials(), line.attendedBy()))
                    .toList();
            var sale = selling.recordAgreed(context, appointment.branchId(), agreed, payment, null);
            store.setStatus(businessId, appointmentId, Status.CHARGED, null, sale.id());
            return store.find(businessId, appointmentId).orElseThrow();
        });
    }

    public AppointmentView detail(AccessContext context, UUID appointmentId) {
        requireEnabled(context);
        var view = store.find(context.businessId(), appointmentId).orElseThrow(DomainException::notFound);
        if (!context.allows(Permission.SALES_SELL, view.branchId(), context.personId())) {
            throw DomainException.notFound();
        }
        return view;
    }

    public AppointmentSettings settings(AccessContext context) {
        requireEnabled(context);
        var hours = store.hours(context.businessId());
        return new AppointmentSettings(hours.opens(), hours.closes(), hours.closedDays().stream().sorted().toList(), hours.slotMinutes(),
                store.services(context.businessId()));
    }

    /** The owner, or whoever configures the business, sets the hours and how long each service takes. */
    public AppointmentSettings saveSettings(AccessContext context, AppointmentSettings settings) {
        requireEnabled(context);
        if (!context.owner() && !context.has(Permission.BUSINESS_CONFIGURE)) {
            throw DomainException.forbidden();
        }
        if (settings.opensAt() == null || settings.closesAt() == null || !settings.closesAt().isAfter(settings.opensAt())) {
            throw AppointmentRules.invalid("INVALID_HOURS", "La hora de cierre debe ser después de la de apertura.");
        }
        if (!SLOTS.contains(settings.slotMinutes())) {
            throw AppointmentRules.invalid("INVALID_SLOT", "El turno dura 10, 15, 20, 30 o 60 minutos.");
        }
        var closed = new HashSet<Integer>(settings.closedDays() == null ? List.of() : settings.closedDays());
        if (closed.stream().anyMatch(day -> day == null || day < 1 || day > 7) || closed.size() == 7) {
            throw AppointmentRules.invalid("INVALID_DAYS", "Elige los días que el negocio cierra, sin cerrar toda la semana.");
        }
        var durations = new HashMap<UUID, Integer>();
        for (var service : settings.services() == null ? List.<ServiceMinutes>of() : settings.services()) {
            if (service.productId() == null || service.minutes() < 5 || service.minutes() > 480) {
                throw AppointmentRules.invalid("INVALID_DURATION", "Cada servicio dura entre 5 minutos y 8 horas.");
            }
            durations.put(service.productId(), service.minutes());
        }
        var businessId = context.businessId();
        sales.inTransaction(businessId, () -> {
            store.saveHours(businessId, new Hours(settings.opensAt(), settings.closesAt(), Set.copyOf(closed), settings.slotMinutes()));
            store.saveDurations(businessId, durations);
            return null;
        });
        return settings(context);
    }

    private void requireFree(AccessContext context, UUID staffId, LocalDateTime startsAt, int minutes, UUID except) {
        var businessId = context.businessId();
        AppointmentRules.requireBookable(store.hours(businessId), startsAt, minutes, now());
        if (staffId == null) {
            return;
        }
        if (store.professionals(businessId).stream().noneMatch(person -> person.personId().equals(staffId))) {
            throw AppointmentRules.invalid("STAFF_NOT_FOUND", "Elige a una persona del equipo.");
        }
        var day = startsAt.toLocalDate();
        store.lockAgenda(businessId, staffId, day);
        var busy = store.busy(businessId, staffId, day.atStartOfDay(), day.plusDays(1).atStartOfDay(), except);
        if (AppointmentRules.clashes(busy, startsAt, minutes)) {
            throw new DomainException(Kind.CONFLICT, "SLOT_TAKEN", "Esa persona ya tiene una cita a esa hora. Elige otra hora.");
        }
    }

    private List<ServiceOption> services(AccessContext context, List<UUID> serviceIds) {
        var ids = serviceIds == null ? List.<UUID>of() : List.copyOf(new LinkedHashSet<>(serviceIds));
        if (ids.isEmpty() || ids.size() > AppointmentRules.MAX_SERVICES) {
            throw AppointmentRules.invalid("SERVICES_REQUIRED", "Elige de 1 a %d servicios.".formatted(AppointmentRules.MAX_SERVICES));
        }
        var options = store.serviceOptions(context.businessId(), ids);
        if (options.size() != ids.size()) {
            throw AppointmentRules.invalid("SERVICE_NOT_FOUND", "Uno de los servicios no existe o ya no se ofrece.");
        }
        return options;
    }

    private static int minutes(List<ServiceOption> services) {
        return services.stream().mapToInt(ServiceOption::minutes).sum();
    }

    private Locked lockOpen(AccessContext context, UUID appointmentId) {
        var appointment = store.lock(context.businessId(), appointmentId).orElseThrow(DomainException::notFound);
        requireSeller(context, appointment.branchId());
        if (!appointment.status().open()) {
            throw new DomainException(Kind.CONFLICT, "APPOINTMENT_CLOSED", "Esta cita ya se cobró, se canceló o el cliente no vino.");
        }
        return appointment;
    }

    private static void requireSeller(AccessContext context, UUID branchId) {
        if (!context.allows(Permission.SALES_SELL, branchId, context.personId())) {
            throw DomainException.notFound();
        }
    }

    private void requireEnabled(AccessContext context) {
        if (!store.enabled(context.businessId())) {
            throw new DomainException(Kind.FORBIDDEN, "APPOINTMENTS_NOT_ENABLED", "Este negocio no tiene activadas las citas.");
        }
    }

    private LocalDateTime now() {
        return LocalDateTime.now(clock.withZone(LIMA));
    }

    private static String clean(String text) {
        return text == null || text.isBlank() ? null : text.strip();
    }
}
