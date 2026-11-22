package com.businessplatform.sales.adapter.out;

import com.businessplatform.sales.application.port.AppointmentStore;
import com.businessplatform.sales.domain.AppointmentModels.AppointmentView;
import com.businessplatform.sales.domain.AppointmentModels.BookedService;
import com.businessplatform.sales.domain.AppointmentModels.Professional;
import com.businessplatform.sales.domain.AppointmentModels.ServiceMinutes;
import com.businessplatform.sales.domain.AppointmentRules;
import com.businessplatform.sales.domain.AppointmentRules.Busy;
import com.businessplatform.sales.domain.AppointmentRules.Hours;
import com.businessplatform.sales.domain.AppointmentRules.Status;
import com.businessplatform.sales.domain.SaleRules;
import com.businessplatform.tenancy.TenancyService;
import java.sql.Array;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Time;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class JdbcAppointmentStore implements AppointmentStore {

    private static final ZoneId LIMA = ZoneId.of("America/Lima");
    private static final String OCCUPYING = "status NOT IN ('CANCELLED', 'NO_SHOW')";

    /** Earlier no-shows count by the customer in the list or, without one, by the phone. */
    private static final String VIEW = """
            SELECT a.*, concat_ws(' ', st.first_names, st.paternal_surname) AS staff_name, s.number AS sale_number,
                   (SELECT count(*) FROM appointment o
                    WHERE o.status = 'NO_SHOW' AND o.starts_at < a.starts_at AND o.id <> a.id
                      AND ((a.customer_id IS NOT NULL AND o.customer_id = a.customer_id)
                           OR (a.customer_id IS NULL AND a.customer_phone IS NOT NULL AND o.customer_phone = a.customer_phone))) AS no_shows
            FROM appointment a
            LEFT JOIN staff_member st ON st.person_id = a.staff_id
            LEFT JOIN sale s ON s.id = a.sale_id
            """;

    private final TenancyService tenancy;

    JdbcAppointmentStore(TenancyService tenancy) {
        this.tenancy = tenancy;
    }

    private JdbcTemplate jdbc(UUID businessId) {
        return tenancy.open(businessId).jdbc();
    }

    private static Timestamp at(LocalDateTime local) {
        return Timestamp.from(local.atZone(LIMA).toInstant());
    }

    private static LocalDateTime local(Timestamp timestamp) {
        return LocalDateTime.ofInstant(timestamp.toInstant(), LIMA);
    }

    @Override
    public boolean enabled(UUID businessId) {
        return Boolean.TRUE.equals(jdbc(businessId).queryForObject(
                "SELECT EXISTS (SELECT 1 FROM business_capability WHERE capability = 'APPOINTMENTS')", Boolean.class));
    }

    @Override
    public Hours hours(UUID businessId) {
        return jdbc(businessId).queryForObject("SELECT opens_at, closes_at, closed_days, slot_minutes FROM appointment_setting", (row, i) -> {
            var closed = new HashSet<Integer>();
            for (var day : (Object[]) row.getArray("closed_days").getArray()) {
                closed.add(((Number) day).intValue());
            }
            return new Hours(row.getTime("opens_at").toLocalTime(), row.getTime("closes_at").toLocalTime(), Set.copyOf(closed), row.getInt("slot_minutes"));
        });
    }

    @Override
    public void saveHours(UUID businessId, Hours hours) {
        var jdbc = jdbc(businessId);
        jdbc.update(connection -> {
            var statement = connection.prepareStatement(
                    "UPDATE appointment_setting SET opens_at = ?, closes_at = ?, closed_days = ?, slot_minutes = ?, updated_at = now()");
            statement.setTime(1, Time.valueOf(hours.opens()));
            statement.setTime(2, Time.valueOf(hours.closes()));
            Array days = connection.createArrayOf("smallint", hours.closedDays().stream().sorted().map(Integer::shortValue).toArray());
            statement.setArray(3, days);
            statement.setInt(4, hours.slotMinutes());
            return statement;
        });
    }

    @Override
    public List<ServiceMinutes> services(UUID businessId) {
        return jdbc(businessId).query("""
                SELECT p.id, p.name, coalesce(d.minutes, ?) AS minutes FROM product p LEFT JOIN service_duration d ON d.product_id = p.id
                WHERE p.kind = 'SERVICE' AND p.status = 'ACTIVE' ORDER BY lower(p.name)
                """, (row, i) -> new ServiceMinutes(row.getObject("id", UUID.class), row.getString("name"), row.getInt("minutes")),
                AppointmentRules.DEFAULT_MINUTES);
    }

    @Override
    public void saveDurations(UUID businessId, Map<UUID, Integer> minutesByService) {
        var jdbc = jdbc(businessId);
        minutesByService.forEach((productId, minutes) -> jdbc.update("""
                INSERT INTO service_duration (product_id, minutes) SELECT id, ? FROM product WHERE id = ? AND kind = 'SERVICE'
                ON CONFLICT (product_id) DO UPDATE SET minutes = excluded.minutes
                """, minutes, productId));
    }

    @Override
    public List<ServiceOption> serviceOptions(UUID businessId, List<UUID> productIds) {
        var found = new LinkedHashMap<UUID, ServiceOption>();
        jdbc(businessId).query("""
                SELECT p.id, p.name, coalesce(d.minutes, ?) AS minutes, pp.id AS presentation_id, pp.price_cents
                FROM product p
                JOIN LATERAL (SELECT * FROM product_presentation x WHERE x.product_id = p.id ORDER BY x.is_default DESC, x.position, x.id LIMIT 1) pp ON true
                LEFT JOIN service_duration d ON d.product_id = p.id
                WHERE p.id = ANY (?) AND p.kind = 'SERVICE' AND p.status = 'ACTIVE'
                """, (ResultSet row) -> {
            found.put(row.getObject("id", UUID.class), new ServiceOption(row.getObject("id", UUID.class), row.getObject("presentation_id", UUID.class),
                    row.getString("name"), row.getInt("minutes"), row.getLong("price_cents")));
        }, AppointmentRules.DEFAULT_MINUTES, productIds.toArray(UUID[]::new));
        // In the order the customer asked for them.
        return productIds.stream().filter(found::containsKey).map(found::get).toList();
    }

    @Override
    public List<Professional> professionals(UUID businessId) {
        return jdbc(businessId).query("""
                SELECT person_id, concat_ws(' ', first_names, paternal_surname) AS name FROM staff_member WHERE status = 'active'
                ORDER BY lower(first_names), lower(paternal_surname)
                """, (row, i) -> new Professional(row.getObject("person_id", UUID.class), row.getString("name")));
    }

    @Override
    public Optional<CustomerContact> customer(UUID businessId, UUID customerId) {
        return jdbc(businessId).query("""
                SELECT coalesce(legal_name, concat_ws(' ', first_names, paternal_surname, maternal_surname)) AS name, phone
                FROM customer WHERE id = ?
                """, (row, i) -> new CustomerContact(row.getString("name"), row.getString("phone")), customerId).stream().findFirst();
    }

    @Override
    public void lockAgenda(UUID businessId, UUID staffId, LocalDate day) {
        jdbc(businessId).query("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))", (ResultSet row) -> { }, "agenda:" + staffId + ":" + day);
    }

    @Override
    public List<Busy> busy(UUID businessId, UUID staffId, LocalDateTime from, LocalDateTime until, UUID except) {
        return jdbc(businessId).query("""
                SELECT starts_at, ends_at FROM appointment
                WHERE staff_id = ? AND starts_at < ? AND ends_at > ? AND %s AND id IS DISTINCT FROM ?
                """.formatted(OCCUPYING), (row, i) -> new Busy(local(row.getTimestamp("starts_at")), local(row.getTimestamp("ends_at"))),
                staffId, at(until), at(from), except);
    }

    @Override
    public void insert(UUID businessId, NewAppointment appointment) {
        var jdbc = jdbc(businessId);
        jdbc.update("""
                INSERT INTO appointment (id, branch_id, staff_id, customer_id, customer_name, customer_phone, starts_at, ends_at, note, created_by)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, appointment.id(), appointment.branchId(), appointment.staffId(), appointment.customerId(), appointment.customerName(),
                appointment.customerPhone(), at(appointment.startsAt()), at(appointment.endsAt()), appointment.note(), appointment.createdBy());
        var position = 0;
        for (var service : appointment.services()) {
            jdbc.update("INSERT INTO appointment_service (appointment_id, position, product_id, presentation_id, name, minutes) VALUES (?, ?, ?, ?, ?, ?)",
                    appointment.id(), ++position, service.productId(), service.presentationId(), service.name(), service.minutes());
        }
    }

    @Override
    public Optional<Locked> lock(UUID businessId, UUID appointmentId) {
        return jdbc(businessId).query("SELECT id, version, branch_id, staff_id, status, starts_at, ends_at FROM appointment WHERE id = ? FOR UPDATE",
                (row, i) -> new Locked(row.getObject("id", UUID.class), row.getInt("version"), row.getObject("branch_id", UUID.class),
                        row.getObject("staff_id", UUID.class), Status.valueOf(row.getString("status")), local(row.getTimestamp("starts_at")),
                        local(row.getTimestamp("ends_at"))), appointmentId).stream().findFirst();
    }

    @Override
    public void reschedule(UUID businessId, UUID appointmentId, UUID staffId, LocalDateTime startsAt, LocalDateTime endsAt) {
        jdbc(businessId).update("""
                UPDATE appointment SET staff_id = ?, starts_at = ?, ends_at = ?, version = version + 1, updated_at = now() WHERE id = ?
                """, staffId, at(startsAt), at(endsAt), appointmentId);
    }

    @Override
    public void setStatus(UUID businessId, UUID appointmentId, Status status, String note, UUID saleId) {
        jdbc(businessId).update("""
                UPDATE appointment SET status = ?, status_note = ?, sale_id = ?, version = version + 1, updated_at = now() WHERE id = ?
                """, status.name(), note, saleId, appointmentId);
    }

    @Override
    public Optional<AppointmentView> find(UUID businessId, UUID appointmentId) {
        return views(businessId, VIEW + " WHERE a.id = ?", appointmentId).stream().findFirst();
    }

    @Override
    public List<AppointmentView> day(UUID businessId, UUID branchId, LocalDate day) {
        return views(businessId, VIEW + " WHERE a.branch_id = ? AND a.starts_at >= ? AND a.starts_at < ? ORDER BY a.starts_at, a.created_at",
                branchId, at(day.atStartOfDay()), at(day.plusDays(1).atStartOfDay()));
    }

    private List<AppointmentView> views(UUID businessId, String sql, Object... arguments) {
        var jdbc = jdbc(businessId);
        var rows = jdbc.query(sql, JdbcAppointmentStore::row, arguments);
        if (rows.isEmpty()) {
            return List.of();
        }
        var services = new LinkedHashMap<UUID, List<BookedService>>();
        jdbc.query("""
                SELECT s.appointment_id, s.product_id, s.name, s.minutes, coalesce(pp.price_cents, 0) AS price_cents
                FROM appointment_service s LEFT JOIN product_presentation pp ON pp.id = s.presentation_id
                WHERE s.appointment_id = ANY (?) ORDER BY s.appointment_id, s.position
                """, (ResultSet row) -> {
            services.computeIfAbsent(row.getObject("appointment_id", UUID.class), key -> new ArrayList<>())
                    .add(new BookedService(row.getObject("product_id", UUID.class), row.getString("name"), row.getInt("minutes"), row.getLong("price_cents")));
        }, (Object) rows.stream().map(AppointmentView::id).toArray(UUID[]::new));
        return rows.stream().map(view -> {
            var booked = services.getOrDefault(view.id(), List.of());
            return new AppointmentView(view.id(), view.version(), view.branchId(), view.staffId(), view.staffName(), view.customerId(),
                    view.customerName(), view.customerPhone(), view.startsAt(), view.endsAt(), view.status(), view.statusNote(), view.note(),
                    List.copyOf(booked), booked.stream().mapToLong(BookedService::priceCents).sum(), view.earlierNoShows(), view.saleId(), view.saleCode());
        }).toList();
    }

    private static AppointmentView row(ResultSet row, int index) throws SQLException {
        var saleNumber = row.getObject("sale_number", Long.class);
        return new AppointmentView(row.getObject("id", UUID.class), row.getInt("version"), row.getObject("branch_id", UUID.class),
                row.getObject("staff_id", UUID.class), row.getString("staff_name") == null || row.getString("staff_name").isBlank() ? null : row.getString("staff_name"),
                row.getObject("customer_id", UUID.class), row.getString("customer_name"), row.getString("customer_phone"), local(row.getTimestamp("starts_at")),
                local(row.getTimestamp("ends_at")), Status.valueOf(row.getString("status")), row.getString("status_note"), row.getString("note"), List.of(), 0,
                row.getInt("no_shows"), row.getObject("sale_id", UUID.class), saleNumber == null ? null : SaleRules.code(saleNumber));
    }
}
