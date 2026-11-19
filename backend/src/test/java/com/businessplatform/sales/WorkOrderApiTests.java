package com.businessplatform.sales;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.businessplatform.PlatformIntegrationTest;
import com.businessplatform.tenancy.TenancyService;
import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

class WorkOrderApiTests extends PlatformIntegrationTest {

    private static final String NEW_PASSWORD = "otra frase larga y segura";
    private static final String RECEPTION = """
            "customer":{"firstNames":"Pedro","paternalSurname":"Huamán","phone":"987654321"},
            "item":{"description":"Moto Honda CB190","plate":"1234-AB","mileage":15000,"condition":"Rayón en el tanque","accessories":"Casco"},
            "problem":"Ruido al frenar"
            """;

    @Autowired
    private TenancyService tenancy;

    private record Item(String id, String presentationId, int priceCents) {

        String line(long quantity, String extra) {
            return "{\"productId\":\"%s\",\"presentationId\":\"%s\",\"quantity\":%d,\"seenPriceCents\":%d%s}".formatted(id, presentationId, quantity, priceCents, extra);
        }
    }

    private record Worker(Cookie session, String personId) {}

    @Test
    void onlyWhatTheCustomerApprovedIsWorkedAndCharged() throws Exception {
        var owner = workshop();
        var oilChange = create(owner, "Cambio de aceite", "SERVICE", 3_000);
        var oil = create(owner, "Aceite 20W50", "PRODUCT", 4_000);
        var plug = create(owner, "Bujía", "PRODUCT", 1_500);
        var mechanic = worker(owner, "SERVICE_PROFESSIONAL");

        var created = receive(owner.session(), owner, "\"promisedOn\":\"%s\"".formatted(LocalDate.now(ZoneId.of("America/Lima")).plusDays(2)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value("OT-00000001"))
                .andExpect(jsonPath("$.status").value("RECEIVED"))
                .andExpect(jsonPath("$.customerName").value("Pedro Huamán"))
                .andExpect(jsonPath("$.item.plate").value("1234-AB"))
                .andExpect(jsonPath("$.item.mileage").value(15_000));
        var order = JsonPath.<String>read(created.andReturn().getResponse().getContentAsString(), "$.id");

        var quoted = act(owner.session(), owner, order, "items", "{\"lines\":[%s,%s,%s]}".formatted(
                        oilChange.line(1000, ",\"attendedBy\":\"%s\"".formatted(mechanic.personId())), oil.line(1000, ""), plug.line(2000, "")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("QUOTED"))
                .andExpect(jsonPath("$.quotedCents").value(10_000))
                .andExpect(jsonPath("$.items[0].decision").value("PENDING"))
                .andExpect(jsonPath("$.items[0].attendedByName").value("Luis Alberto Tineo"));
        var body = quoted.andReturn().getResponse().getContentAsString();
        var serviceItem = JsonPath.<String>read(body, "$.items[0].id");
        var oilItem = JsonPath.<String>read(body, "$.items[1].id");
        var plugItem = JsonPath.<String>read(body, "$.items[2].id");

        act(owner.session(), owner, order, "status", "{\"status\":\"IN_PROGRESS\"}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("NOT_APPROVED"));
        act(owner.session(), owner, order, "approvals", "{\"itemIds\":[\"%s\",\"%s\"],\"decision\":\"APPROVED\",\"method\":\"WHATSAPP\",\"note\":\"Dijo que sí\"}"
                        .formatted(serviceItem, oilItem))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.items[0].decision").value("APPROVED"))
                .andExpect(jsonPath("$.items[0].approvalMethod").value("WHATSAPP"));
        act(owner.session(), owner, order, "approvals", "{\"itemIds\":[\"%s\"],\"decision\":\"DECLINED\",\"method\":\"CALL\"}".formatted(plugItem))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.approvedCents").value(7_000));
        act(owner.session(), owner, order, "approvals", "{\"itemIds\":[\"%s\"],\"decision\":\"APPROVED\",\"method\":\"CALL\"}".formatted(plugItem))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ALREADY_DECIDED"));
        act(owner.session(), owner, order, "status", "{\"status\":\"IN_PROGRESS\"}").andExpect(status().isCreated());
        act(mechanic.session(), owner, order, "status", "{\"status\":\"READY\"}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("READY"));
        assertThat(stockOf(owner, oil)).isEqualTo(10_000);

        act(owner.session(), owner, order, "charge", "{\"payment\":{\"method\":\"CASH\",\"tenderedCents\":10000}}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("DELIVERED"))
                .andExpect(jsonPath("$.saleCode").value("CI-00000001"));
        assertThat(stockOf(owner, oil)).isEqualTo(9_000);
        assertThat(stockOf(owner, plug)).isEqualTo(10_000);
        var saleId = JsonPath.<String>read(
                mvc.perform(get("/api/v1/businesses/{id}/work-orders/{o}", owner.businessId(), order).cookie(owner.session())).andReturn().getResponse().getContentAsString(),
                "$.saleId");
        mvc.perform(get("/api/v1/businesses/{id}/sales/{s}", owner.businessId(), saleId).cookie(owner.session()))
                .andExpect(jsonPath("$.totalCents").value(7_000))
                .andExpect(jsonPath("$.payment.changeCents").value(3_000))
                .andExpect(jsonPath("$.lines.length()").value(2))
                .andExpect(jsonPath("$.lines[0].attendedBy").value(mechanic.personId()));
        act(owner.session(), owner, order, "charge", "{\"payment\":{\"method\":\"CASH\"}}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("WORK_ORDER_CLOSED"));
        act(owner.session(), owner, order, "items", "{\"lines\":[%s]}".formatted(plug.line(1000, "")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("WORK_ORDER_CLOSED"));
    }

    @Test
    void eachWorkshopDecidesHowApprovalIsRecorded() throws Exception {
        var owner = workshop();
        var oil = create(owner, "Aceite 20W50", "PRODUCT", 4_000);
        var order = id(receive(owner.session(), owner, null));
        var item = JsonPath.<String>read(
                act(owner.session(), owner, order, "items", "{\"lines\":[%s]}".formatted(oil.line(1000, ""))).andReturn().getResponse().getContentAsString(), "$.items[0].id");

        mvc.perform(signed(put("/api/v1/businesses/{id}/work-order-settings", owner.businessId()), owner.session()).content("{\"requireSignature\":true}"))
                .andExpect(status().isNoContent());
        act(owner.session(), owner, order, "approvals", "{\"itemIds\":[\"%s\"],\"decision\":\"APPROVED\",\"method\":\"WHATSAPP\"}".formatted(item))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("SIGNATURE_REQUIRED"));
        act(owner.session(), owner, order, "approvals", "{\"itemIds\":[\"%s\"],\"decision\":\"APPROVED\",\"method\":\"SIGNED\"}".formatted(item))
                .andExpect(status().isCreated());

        act(owner.session(), owner, order, "items", "{\"lines\":[%s]}".formatted(oil.line(1000, ""))).andExpect(status().isCreated());
        act(owner.session(), owner, order, "charge", "{\"payment\":{\"method\":\"CASH\"}}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PENDING_APPROVAL"));
        act(owner.session(), owner, order, "status", "{\"status\":\"CANCELLED\"}").andExpect(status().isBadRequest());
        act(owner.session(), owner, order, "status", "{\"status\":\"CANCELLED\",\"note\":\"El cliente se llevó la moto\"}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("CANCELLED"));

        var second = id(receive(owner.session(), owner, null));
        mvc.perform(get("/api/v1/businesses/{id}/branches/{b}/work-orders", owner.businessId(), branch(owner)).cookie(owner.session()))
                .andExpect(jsonPath("$[0].id").value(second))
                .andExpect(jsonPath("$[0].description").value("Moto Honda CB190"))
                .andExpect(jsonPath("$[1].status").value("CANCELLED"));

        var jdbc = tenancy.open(owner.businessId()).jdbc();
        for (var table : List.of("work_order", "work_order_item", "work_order_decision", "work_order_status")) {
            assertThatThrownBy(() -> jdbc.update("DELETE FROM " + table)).hasMessageContaining("append-only");
        }
    }

    @Test
    void businessesWithoutWorkOrdersCannotOpenThem() throws Exception {
        var owner = registerBusiness();
        receive(owner.session(), owner, null)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("WORK_ORDERS_NOT_ENABLED"));
        var workshop = workshop();
        var order = id(receive(workshop.session(), workshop, null));
        mvc.perform(get("/api/v1/businesses/{id}/work-orders/{o}", workshop.businessId(), order).cookie(owner.session())).andExpect(status().isNotFound());
        receive(workshop.session(), workshop, null);
        mvc.perform(signed(post("/api/v1/businesses/{id}/work-orders", workshop.businessId()), workshop.session())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content("{\"branchId\":\"%s\",\"customer\":{\"firstNames\":\" \"},\"item\":{\"description\":\"Moto\"},\"problem\":\"Ruido\"}".formatted(branch(workshop))))
                .andExpect(status().isUnprocessableContent());
    }

    private ResultActions receive(Cookie session, Owner owner, String extra) throws Exception {
        return mvc.perform(signed(post("/api/v1/businesses/{id}/work-orders", owner.businessId()), session)
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .content("{\"branchId\":\"%s\",%s%s}".formatted(branch(owner), RECEPTION, extra == null ? "" : "," + extra)));
    }

    private static String id(ResultActions created) throws Exception {
        return JsonPath.read(created.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
    }

    private ResultActions act(Cookie session, Owner owner, String order, String action, String body) throws Exception {
        return mvc.perform(signed(post("/api/v1/businesses/{id}/work-orders/{o}/" + action, owner.businessId(), order), session)
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .content(body));
    }

    private Owner workshop() throws Exception {
        var phone = nextPhone();
        var result = mvc.perform(post("/api/v1/onboarding/businesses")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"tradeName":"Taller de prueba","districtCode":"050101","categoryCodes":["vehicle-workshop"],
                                 "ownerFirstNames":"Ana María","ownerPaternalSurname":"Quispe","ownerMaternalSurname":"Rojas",
                                 "phone":"%s","password":"%s"}
                                """.formatted(phone, PASSWORD)))
                .andExpect(status().isCreated())
                .andReturn();
        return ownerFrom(result, phone);
    }

    private Item create(Owner owner, String name, String kind, int priceCents) throws Exception {
        var created = mvc.perform(signed(post("/api/v1/businesses/{id}/products", owner.businessId()), owner.session())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content("""
                                {"kind":"%s","name":"%s","unit":"UNIT","tracking":"NONE","requiresPrescription":false,
                                 "presentations":[{"name":"Unidad","factor":1000,"priceCents":%d}]}
                                """.formatted(kind, name, priceCents)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        var id = JsonPath.<String>read(created, "$.id");
        if (kind.equals("PRODUCT")) {
            mvc.perform(signed(post("/api/v1/businesses/{id}/stock-movements", owner.businessId()), owner.session())
                            .header("Idempotency-Key", UUID.randomUUID().toString())
                            .content("{\"productId\":\"%s\",\"branchId\":\"%s\",\"action\":\"OPENING\",\"quantity\":10000,\"totalCostCents\":10000}".formatted(id, branch(owner))))
                    .andExpect(status().isCreated());
        }
        var detail = mvc.perform(get("/api/v1/businesses/{id}/products/{p}", owner.businessId(), id).cookie(owner.session()))
                .andReturn().getResponse().getContentAsString();
        return new Item(id, JsonPath.read(detail, "$.presentations[0].id"), priceCents);
    }

    private long stockOf(Owner owner, Item product) throws Exception {
        var detail = mvc.perform(get("/api/v1/businesses/{id}/products/{p}", owner.businessId(), product.id()).cookie(owner.session()))
                .andReturn().getResponse().getContentAsString();
        return JsonPath.<Number>read(detail, "$.stock").longValue();
    }

    private String branch(Owner owner) throws Exception {
        var branches = mvc.perform(get("/api/v1/businesses/{id}/branches", owner.businessId()).cookie(owner.session()))
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(branches, "$[0].id");
    }

    private Worker worker(Owner owner, String template) throws Exception {
        var roles = mvc.perform(get("/api/v1/businesses/{id}/roles", owner.businessId()).cookie(owner.session()))
                .andReturn().getResponse().getContentAsString();
        var roleId = JsonPath.<List<String>>read(roles, "$[?(@.templateCode=='%s')].id".formatted(template)).getFirst();
        var phone = nextPhone();
        var body = """
                {"firstNames":"Luis Alberto","paternalSurname":"Tineo","maternalSurname":"Cárdenas",
                 "phone":"%s","roleId":"%s","branchIds":["%s"]}
                """.formatted(phone, roleId, branch(owner));
        var added = mvc.perform(signed(post("/api/v1/businesses/{id}/staff", owner.businessId()), owner.session()).content(body))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        var temporary = JsonPath.<String>read(added, "$.temporaryPassword");
        var session = login(phone, temporary);
        mvc.perform(signed(post("/api/v1/auth/password"), session)
                        .content("{\"currentPassword\":\"%s\",\"newPassword\":\"%s\"}".formatted(temporary, NEW_PASSWORD)))
                .andExpect(status().isNoContent());
        var me = mvc.perform(get("/api/v1/me").cookie(session)).andReturn().getResponse().getContentAsString();
        return new Worker(session, JsonPath.read(me, "$.person.id"));
    }
}
