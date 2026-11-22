package com.businessplatform.sales;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.businessplatform.PlatformIntegrationTest;
import com.businessplatform.tenancy.TenancyService;
import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;

class AppointmentApiTests extends PlatformIntegrationTest {

    /** Next week's Monday: always open with the default hours and never in the past. */
    private static final LocalDate MONDAY = LocalDate.now(ZoneId.of("America/Lima")).plusWeeks(1).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));

    @Autowired
    private TenancyService tenancy;

    @Autowired
    private JdbcTemplate control;

    private record Shop(Owner owner, String branch, String barber, String cut, String beard) {}

    private Shop shop() throws Exception {
        var owner = registerBusiness();
        tenancy.open(owner.businessId()).jdbc().update(
                "INSERT INTO business_capability (capability) VALUES ('SERVICES'), ('APPOINTMENTS'), ('STAFF_COMMISSIONS') ON CONFLICT DO NOTHING");
        var barber = control.queryForObject("SELECT id FROM person WHERE phone = ?", UUID.class, owner.phone()).toString();
        return new Shop(owner, branch(owner), barber, service(owner, "Corte clásico", 2_500), service(owner, "Perfilado de barba", 1_500));
    }

    @Test
    void anAppointmentIsBookedWithoutClashesAndChargedAsASale() throws Exception {
        var shop = shop();
        var owner = shop.owner();
        // Beard takes 15 minutes, the cut the default 30: together 45.
        mvc.perform(signed(put("/api/v1/businesses/{id}/appointment-settings", owner.businessId()), owner.session())
                        .content("{\"opensAt\":\"09:00\",\"closesAt\":\"19:00\",\"closedDays\":[7],\"slotMinutes\":15,\"services\":[{\"productId\":\"%s\",\"minutes\":15}]}"
                                .formatted(shop.beard())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.services[?(@.name=='Perfilado de barba')].minutes").value(15));

        var booked = book(shop, "10:00", shop.cut(), shop.beard(), "Pedro Ramos", "987654321")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.endsAt").value(MONDAY + "T10:45:00"))
                .andExpect(jsonPath("$.totalCents").value(4_000))
                .andExpect(jsonPath("$.status").value("BOOKED"))
                .andReturn().getResponse().getContentAsString();
        var id = JsonPath.<String>read(booked, "$.id");

        // The barber is busy from 10:00 to 10:45: 10:30 clashes, 10:45 does not.
        book(shop, "10:30", shop.cut(), null, "Luis", null).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("SLOT_TAKEN"));
        mvc.perform(get("/api/v1/businesses/{id}/branches/{b}/appointments/free", owner.businessId(), shop.branch()).cookie(owner.session())
                        .param("day", MONDAY.toString()).param("staffId", shop.barber()).param("serviceIds", shop.cut()))
                .andExpect(jsonPath("$[?(@ == '10:00:00')]").isEmpty())
                .andExpect(jsonPath("$[?(@ == '10:45:00')]").isNotEmpty());
        book(shop, "10:07", shop.cut(), null, "Luis", null).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("OFF_SLOT"));

        // Moving it frees 10:00.
        mvc.perform(signed(put("/api/v1/businesses/{id}/appointments/{a}", owner.businessId(), id), owner.session())
                        .content("{\"staffId\":\"%s\",\"startsAt\":\"%sT15:00:00\",\"version\":1}".formatted(shop.barber(), MONDAY)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.startsAt").value(MONDAY + "T15:00:00"));
        var other = JsonPath.<String>read(book(shop, "10:00", shop.cut(), null, "Pedro Ramos", "987654321").andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(), "$.id");
        mvc.perform(signed(post("/api/v1/businesses/{id}/appointments/{a}/status", owner.businessId(), other), owner.session())
                        .content("{\"status\":\"NO_SHOW\"}"))
                .andExpect(jsonPath("$.status").value("NO_SHOW"));

        mvc.perform(get("/api/v1/businesses/{id}/branches/{b}/appointments", owner.businessId(), shop.branch()).cookie(owner.session()).param("day", MONDAY.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.open").value(true))
                .andExpect(jsonPath("$.appointments.length()").value(2))
                .andExpect(jsonPath("$.appointments[?(@.id=='%s')].earlierNoShows".formatted(id)).value(1));

        mvc.perform(signed(post("/api/v1/businesses/{id}/appointments/{a}/charge", owner.businessId(), id), owner.session())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content("{\"payment\":{\"method\":\"CASH\"}}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("CHARGED"))
                .andExpect(jsonPath("$.saleCode").isString());
        var saleId = tenancy.open(owner.businessId()).jdbc().queryForObject("SELECT sale_id FROM appointment WHERE id = ?::uuid", UUID.class, id);
        mvc.perform(get("/api/v1/businesses/{id}/sales/{s}", owner.businessId(), saleId).cookie(owner.session()))
                .andExpect(jsonPath("$.totalCents").value(4_000))
                .andExpect(jsonPath("$.lines[0].attendedBy").value(shop.barber()));
        mvc.perform(signed(post("/api/v1/businesses/{id}/appointments/{a}/charge", owner.businessId(), id), owner.session())
                        .content("{\"payment\":{\"method\":\"CASH\"}}"))
                .andExpect(status().isConflict());
    }

    @Test
    void theAgendaNeedsItsCapabilityAndOnlyTheOwnerSetsTheHours() throws Exception {
        var shop = shop();
        var owner = shop.owner();
        Cookie cashier = worker(owner, "CASHIER");
        book(shop, "11:00", shop.cut(), null, "Ana", "912345678").andExpect(status().isCreated());
        mvc.perform(signed(put("/api/v1/businesses/{id}/appointment-settings", owner.businessId()), cashier)
                        .content("{\"opensAt\":\"09:00\",\"closesAt\":\"19:00\",\"closedDays\":[],\"slotMinutes\":15,\"services\":[]}"))
                .andExpect(status().isForbidden());
        mvc.perform(signed(put("/api/v1/businesses/{id}/appointment-settings", owner.businessId()), owner.session())
                        .content("{\"opensAt\":\"19:00\",\"closesAt\":\"09:00\",\"closedDays\":[],\"slotMinutes\":15,\"services\":[]}"))
                .andExpect(status().isBadRequest());
        mvc.perform(signed(put("/api/v1/businesses/{id}/appointment-settings", owner.businessId()), owner.session())
                        .content("{\"opensAt\":\"09:00\",\"closesAt\":\"19:00\",\"closedDays\":[1,2,3,4,5,6,7],\"slotMinutes\":15,\"services\":[]}"))
                .andExpect(status().isBadRequest());
        mvc.perform(signed(post("/api/v1/businesses/{id}/branches/{b}/appointments", owner.businessId(), shop.branch()), owner.session())
                        .content("{\"customerName\":\"Ana\",\"startsAt\":\"%sT11:00:00\",\"serviceIds\":[]}".formatted(MONDAY)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("SERVICES_REQUIRED"));

        tenancy.open(owner.businessId()).jdbc().update("DELETE FROM business_capability WHERE capability = 'APPOINTMENTS'");
        mvc.perform(get("/api/v1/businesses/{id}/branches/{b}/appointments", owner.businessId(), shop.branch()).cookie(owner.session()).param("day", MONDAY.toString()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("APPOINTMENTS_NOT_ENABLED"));
    }

    @Test
    void wrongBookingsAndMovesAreRefused() throws Exception {
        var shop = shop();
        var owner = shop.owner();
        var url = "/api/v1/businesses/{id}/branches/{b}/appointments";
        for (var body : new String[] {
                "{\"customerName\":\" \",\"startsAt\":\"%sT11:00:00\",\"serviceIds\":[\"%s\"]}",
                "{\"customerName\":\"Ana\",\"customerPhone\":\"12345\",\"startsAt\":\"%sT11:00:00\",\"serviceIds\":[\"%s\"]}",
                "{\"customerName\":\"Ana\",\"startsAt\":\"%sT08:00:00\",\"serviceIds\":[\"%s\"]}",
                "{\"customerName\":\"Ana\",\"customerId\":\"" + UUID.randomUUID() + "\",\"startsAt\":\"%sT11:00:00\",\"serviceIds\":[\"%s\"]}",
                "{\"customerName\":\"Ana\",\"staffId\":\"" + UUID.randomUUID() + "\",\"startsAt\":\"%sT11:00:00\",\"serviceIds\":[\"%s\"]}",
                "{\"customerName\":\"Ana\",\"note\":\"" + "x".repeat(301) + "\",\"startsAt\":\"%sT11:00:00\",\"serviceIds\":[\"%s\"]}"}) {
            mvc.perform(signed(post(url, owner.businessId(), shop.branch()), owner.session()).content(body.formatted(MONDAY, shop.cut())))
                    .andExpect(status().isBadRequest());
        }
        mvc.perform(signed(post(url, owner.businessId(), shop.branch()), owner.session())
                        .content("{\"customerName\":\"Ana\",\"serviceIds\":[\"%s\"]}".formatted(shop.cut())))
                .andExpect(status().isBadRequest());
        mvc.perform(signed(post(url, owner.businessId(), shop.branch()), owner.session())
                        .content("{\"customerName\":\"Ana\",\"startsAt\":\"%sT11:00:00\",\"serviceIds\":[\"%s\"]}".formatted(MONDAY, UUID.randomUUID())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("SERVICE_NOT_FOUND"));

        // A booking with nobody assigned never clashes; once the customer arrives it cannot be moved.
        var id = JsonPath.<String>read(mvc.perform(signed(post(url, owner.businessId(), shop.branch()), owner.session())
                        .content("{\"customerName\":\"Ana\",\"startsAt\":\"%sT11:00:00\",\"serviceIds\":[\"%s\"]}".formatted(MONDAY, shop.cut())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.staffId").doesNotExist())
                .andReturn().getResponse().getContentAsString(), "$.id");
        var move = "/api/v1/businesses/{id}/appointments/{a}";
        mvc.perform(signed(put(move, owner.businessId(), id), owner.session()).content("{\"startsAt\":\"%sT12:00:00\",\"version\":9}".formatted(MONDAY)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("APPOINTMENT_CHANGED"));
        mvc.perform(signed(put(move, owner.businessId(), id), owner.session()).content("{\"version\":1}")).andExpect(status().isBadRequest());
        var status = "/api/v1/businesses/{id}/appointments/{a}/status";
        mvc.perform(signed(post(status, owner.businessId(), id), owner.session()).content("{\"status\":\"CHARGED\"}")).andExpect(status().isBadRequest());
        mvc.perform(signed(post(status, owner.businessId(), id), owner.session()).content("{\"status\":\"ARRIVED\",\"note\":\"" + "x".repeat(201) + "\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(signed(post(status, owner.businessId(), id), owner.session()).content("{\"status\":\"ARRIVED\"}")).andExpect(status().isOk());
        mvc.perform(signed(put(move, owner.businessId(), id), owner.session()).content("{\"startsAt\":\"%sT12:00:00\"}".formatted(MONDAY)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("APPOINTMENT_STARTED"));
        mvc.perform(signed(post(status, owner.businessId(), id), owner.session()).content("{\"status\":\"NO_SHOW\"}"))
                .andExpect(status().isConflict());
        mvc.perform(signed(post(status, owner.businessId(), id), owner.session()).content("{\"status\":\"CANCELLED\",\"note\":\"Se fue\"}"))
                .andExpect(jsonPath("$.statusNote").value("Se fue"));
        mvc.perform(signed(post(status, owner.businessId(), id), owner.session()).content("{\"status\":\"CANCELLED\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("APPOINTMENT_CLOSED"));
        mvc.perform(get(move, owner.businessId(), id).cookie(owner.session())).andExpect(jsonPath("$.status").value("CANCELLED"));
        mvc.perform(get(move, owner.businessId(), UUID.randomUUID()).cookie(owner.session())).andExpect(status().isNotFound());

        var settings = "/api/v1/businesses/{id}/appointment-settings";
        mvc.perform(get(settings, owner.businessId()).cookie(owner.session())).andExpect(jsonPath("$.slotMinutes").value(15));
        for (var body : new String[] {
                "{\"opensAt\":\"09:00\",\"closesAt\":\"19:00\",\"closedDays\":[],\"slotMinutes\":25,\"services\":[]}",
                "{\"opensAt\":\"09:00\",\"closesAt\":\"19:00\",\"closedDays\":[8],\"slotMinutes\":15,\"services\":[]}",
                "{\"opensAt\":\"09:00\",\"closesAt\":\"19:00\",\"closedDays\":[],\"slotMinutes\":15,\"services\":[{\"productId\":\"%s\",\"minutes\":2}]}".formatted(shop.cut())}) {
            mvc.perform(signed(put(settings, owner.businessId()), owner.session()).content(body)).andExpect(status().isBadRequest());
        }
    }

    private ResultActions book(Shop shop, String time, String service, String secondService, String name, String phone) throws Exception {
        var services = secondService == null ? "\"%s\"".formatted(service) : "\"%s\",\"%s\"".formatted(service, secondService);
        var body = "{\"customerName\":\"%s\",%s\"staffId\":\"%s\",\"startsAt\":\"%sT%s:00\",\"serviceIds\":[%s]}"
                .formatted(name, phone == null ? "" : "\"customerPhone\":\"%s\",".formatted(phone), shop.barber(), MONDAY, time, services);
        return mvc.perform(signed(post("/api/v1/businesses/{id}/branches/{b}/appointments", shop.owner().businessId(), shop.branch()), shop.owner().session())
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .content(body));
    }

    private String service(Owner owner, String name, int priceCents) throws Exception {
        var created = mvc.perform(signed(post("/api/v1/businesses/{id}/products", owner.businessId()), owner.session())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content("""
                                {"kind":"SERVICE","name":"%s","unit":"UNIT","tracking":"NONE","requiresPrescription":false,
                                 "presentations":[{"name":"Servicio","factor":1000,"priceCents":%d}]}
                                """.formatted(name, priceCents)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(created, "$.id");
    }
}
