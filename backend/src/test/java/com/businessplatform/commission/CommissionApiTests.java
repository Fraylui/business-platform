package com.businessplatform.commission;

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

class CommissionApiTests extends PlatformIntegrationTest {

    private static final String NEW_PASSWORD = "otra frase larga y segura";
    private static final String CASH = "{\"method\":\"CASH\"}";

    @Autowired
    private TenancyService tenancy;

    private record Item(String id, String presentationId, int priceCents) {

        String line(long quantity, String extra) {
            return "{\"productId\":\"%s\",\"presentationId\":\"%s\",\"quantity\":%d,\"seenPriceCents\":%d%s}".formatted(id, presentationId, quantity, priceCents, extra);
        }
    }

    private record Worker(Cookie session, String personId) {}

    @Test
    void eachPersonEarnsWhatTheBusinessSet() throws Exception {
        var owner = barbershop();
        var haircut = service(owner, "Corte", 2_000);
        var barber = worker(owner, "SERVICE_PROFESSIONAL");
        var cashier = worker(owner, "CASHIER");

        rule(owner.session(), owner, haircut, "{\"kind\":\"PERCENT\",\"percent\":40}").andExpect(status().isNoContent());
        sell(owner, haircut.line(1000, ",\"unitPriceCents\":1500,\"attendedBy\":\"%s\"".formatted(barber.personId())));
        rule(owner.session(), owner, haircut, "{\"personId\":\"%s\",\"kind\":\"PERCENT\",\"percent\":50}".formatted(barber.personId()))
                .andExpect(status().isNoContent());
        sell(owner, haircut.line(1000, ",\"attendedBy\":\"%s\"".formatted(barber.personId())));
        mvc.perform(signed(put("/api/v1/businesses/{id}/commission-settings", owner.businessId()), owner.session())
                        .content("{\"base\":\"LIST\",\"productGoesTo\":\"ATTENDANT\",\"recordPayments\":true,\"period\":\"WEEK\"}"))
                .andExpect(status().isNoContent());
        sell(owner, haircut.line(1000, ",\"unitPriceCents\":1500,\"attendedBy\":\"%s\"".formatted(barber.personId())));

        mvc.perform(get("/api/v1/businesses/{id}/products/{p}/commission-rules", owner.businessId(), haircut.id()).cookie(owner.session()))
                .andExpect(jsonPath("$[0].personId").doesNotExist())
                .andExpect(jsonPath("$[0].percent").value(40))
                .andExpect(jsonPath("$[1].personName").value("Luis Alberto Tineo"))
                .andExpect(jsonPath("$[1].percent").value(50));
        summary(owner.session(), owner)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.people[0].personId").value(barber.personId()))
                .andExpect(jsonPath("$.people[0].earnedCents").value(600 + 1_000 + 1_000))
                .andExpect(jsonPath("$.people[0].owedCents").value(2_600))
                .andExpect(jsonPath("$.canManage").value(true));
        summary(barber.session(), owner)
                .andExpect(jsonPath("$.people.length()").value(1))
                .andExpect(jsonPath("$.people[0].name").value("Luis Alberto Tineo"))
                .andExpect(jsonPath("$.canManage").value(false));
        summary(cashier.session(), owner).andExpect(jsonPath("$.people.length()").value(0));
        mvc.perform(get("/api/v1/businesses/{id}/commissions/people/{p}", owner.businessId(), barber.personId())
                        .param("from", today()).param("to", today()).cookie(owner.session()))
                .andExpect(jsonPath("$.entries.length()").value(3))
                .andExpect(jsonPath("$.entries[2].productName").value("Corte"))
                .andExpect(jsonPath("$.entries[2].baseCents").value(1_500))
                .andExpect(jsonPath("$.entries[2].amountCents").value(600));
        mvc.perform(get("/api/v1/businesses/{id}/commissions/people/{p}", owner.businessId(), barber.personId())
                        .param("from", today()).param("to", today()).cookie(cashier.session()))
                .andExpect(status().isNotFound());
        rule(barber.session(), owner, haircut, "{\"kind\":\"PERCENT\",\"percent\":90}").andExpect(status().isForbidden());
        rule(owner.session(), owner, haircut, "{\"kind\":\"PERCENT\",\"percent\":120}").andExpect(status().isUnprocessableContent());
    }

    @Test
    void aReturnTakesBackItsCommissionAndPaymentsSettleWhatIsOwed() throws Exception {
        var owner = barbershop();
        var shampoo = product(owner, "Shampoo", 3_000);
        var barber = worker(owner, "SERVICE_PROFESSIONAL");
        rule(owner.session(), owner, shampoo, "{\"kind\":\"FIXED\",\"amountCents\":500}").andExpect(status().isNoContent());
        dayMovement(owner, "{\"type\":\"FLOAT\",\"amountCents\":2000}");

        var sale = JsonPath.<String>read(
                sell(owner, shampoo.line(2000, ",\"attendedBy\":\"%s\"".formatted(barber.personId()))).andReturn().getResponse().getContentAsString(), "$.id");
        var detail = mvc.perform(get("/api/v1/businesses/{id}/sales/{s}", owner.businessId(), sale).cookie(owner.session())).andReturn().getResponse().getContentAsString();
        mvc.perform(signed(post("/api/v1/businesses/{id}/sales/{s}/returns", owner.businessId(), sale), owner.session())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content("{\"reason\":\"No le gustó\",\"lines\":[{\"saleLineId\":\"%s\",\"quantity\":1000,\"destination\":\"SHELF\"}]}"
                                .formatted(JsonPath.<String>read(detail, "$.lines[0].id"))))
                .andExpect(status().isCreated());
        summary(owner.session(), owner).andExpect(jsonPath("$.people[0].owedCents").value(500));

        pay(barber.session(), owner, barber, 500).andExpect(status().isForbidden());
        pay(owner.session(), owner, barber, 900)
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("PAYMENT_EXCEEDS_BALANCE"));
        pay(owner.session(), owner, barber, 500).andExpect(status().isCreated()).andExpect(jsonPath("$.owedCents").value(0));
        summary(owner.session(), owner).andExpect(jsonPath("$.people[0].paidCents").value(500));
        mvc.perform(get("/api/v1/businesses/{id}/branches/{b}/cash-day", owner.businessId(), branch(owner)).cookie(owner.session()))
                .andExpect(jsonPath("$.commissionPaymentsCents").value(500))
                .andExpect(jsonPath("$.expectedCashCents").value(2_000 + 6_000 - 3_000 - 500));

        var jdbc = tenancy.open(owner.businessId()).jdbc();
        for (var table : List.of("commission_entry", "commission_payment", "commission_rule")) {
            assertThatThrownBy(() -> jdbc.update("DELETE FROM " + table)).hasMessageContaining("append-only");
        }
    }

    @Test
    void businessesWithoutCommissionsNeverCountThem() throws Exception {
        var owner = registerBusiness();
        var soap = product(owner, "Jabón", 500);
        rule(owner.session(), owner, soap, "{\"kind\":\"PERCENT\",\"percent\":10}")
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("COMMISSIONS_NOT_ENABLED"));
        sell(owner, soap.line(1000, ""));
        var jdbc = tenancy.open(owner.businessId()).jdbc();
        org.assertj.core.api.Assertions.assertThat(jdbc.queryForObject("SELECT count(*) FROM commission_entry", Long.class)).isZero();
    }

    private static String today() {
        return LocalDate.now(ZoneId.of("America/Lima")).toString();
    }

    private Owner barbershop() throws Exception {
        var phone = nextPhone();
        var result = mvc.perform(post("/api/v1/onboarding/businesses")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"tradeName":"Barbería de prueba","districtCode":"050101","categoryCodes":["barbershop"],
                                 "ownerFirstNames":"Ana María","ownerPaternalSurname":"Quispe","ownerMaternalSurname":"Rojas",
                                 "phone":"%s","password":"%s"}
                                """.formatted(phone, PASSWORD)))
                .andExpect(status().isCreated())
                .andReturn();
        return ownerFrom(result, phone);
    }

    private ResultActions rule(Cookie session, Owner owner, Item item, String body) throws Exception {
        return mvc.perform(signed(put("/api/v1/businesses/{id}/products/{p}/commission-rules", owner.businessId(), item.id()), session).content(body));
    }

    private ResultActions summary(Cookie session, Owner owner) throws Exception {
        return mvc.perform(get("/api/v1/businesses/{id}/commissions", owner.businessId()).param("from", today()).param("to", today()).cookie(session));
    }

    private ResultActions pay(Cookie session, Owner owner, Worker worker, long cents) throws Exception {
        return mvc.perform(signed(post("/api/v1/businesses/{id}/commission-payments", owner.businessId()), session)
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .content("{\"personId\":\"%s\",\"branchId\":\"%s\",\"method\":\"CASH\",\"amountCents\":%d}".formatted(worker.personId(), branch(owner), cents)));
    }

    private ResultActions sell(Owner owner, String... lines) throws Exception {
        return mvc.perform(signed(post("/api/v1/businesses/{id}/sales", owner.businessId()), owner.session())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content("{\"branchId\":\"%s\",\"payment\":%s,\"lines\":[%s]}".formatted(branch(owner), CASH, String.join(",", lines))))
                .andExpect(status().isCreated());
    }

    private void dayMovement(Owner owner, String body) throws Exception {
        mvc.perform(signed(post("/api/v1/businesses/{id}/branches/{b}/cash-day-movements", owner.businessId(), branch(owner)), owner.session())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content(body))
                .andExpect(status().isCreated());
    }

    private Item service(Owner owner, String name, int priceCents) throws Exception {
        return create(owner, name, "SERVICE", priceCents, false);
    }

    private Item product(Owner owner, String name, int priceCents) throws Exception {
        return create(owner, name, "PRODUCT", priceCents, true);
    }

    private Item create(Owner owner, String name, String kind, int priceCents, boolean stocked) throws Exception {
        var created = mvc.perform(signed(post("/api/v1/businesses/{id}/products", owner.businessId()), owner.session())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content("""
                                {"kind":"%s","name":"%s","unit":"UNIT","tracking":"NONE","requiresPrescription":false,
                                 "presentations":[{"name":"Unidad","factor":1000,"priceCents":%d}]}
                                """.formatted(kind, name, priceCents)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        var id = JsonPath.<String>read(created, "$.id");
        if (stocked) {
            mvc.perform(signed(post("/api/v1/businesses/{id}/stock-movements", owner.businessId()), owner.session())
                            .header("Idempotency-Key", UUID.randomUUID().toString())
                            .content("{\"productId\":\"%s\",\"branchId\":\"%s\",\"action\":\"OPENING\",\"quantity\":10000,\"totalCostCents\":10000}".formatted(id, branch(owner))))
                    .andExpect(status().isCreated());
        }
        var detail = mvc.perform(get("/api/v1/businesses/{id}/products/{p}", owner.businessId(), id).cookie(owner.session()))
                .andReturn().getResponse().getContentAsString();
        return new Item(id, JsonPath.read(detail, "$.presentations[0].id"), priceCents);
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
