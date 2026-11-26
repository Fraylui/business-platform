package com.businessplatform.backoffice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.businessplatform.PlatformIntegrationTest;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

class BackofficeApiTests extends PlatformIntegrationTest {

    @Autowired
    private JdbcTemplate control;

    /** A person who runs the platform: an operator with two-step verification on. */
    private Owner operator() throws Exception {
        var operator = registerBusiness();
        var personId = control.queryForObject("SELECT id FROM person WHERE phone = ?", UUID.class, operator.phone());
        control.update("INSERT INTO platform_operator (person_id) VALUES (?)", personId);
        control.update("INSERT INTO two_step_secret (person_id, encrypted_secret, confirmed_at) VALUES (?, '\\x00'::bytea, now())", personId);
        return operator;
    }

    @Test
    void thePanelDoesNotExistForAnyoneElse() throws Exception {
        var owner = registerBusiness();
        mvc.perform(get("/api/v1/backoffice/overview").cookie(owner.session())).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/backoffice/me").cookie(owner.session())).andExpect(jsonPath("$.operator").value(false));
        // An operator without two-step verification is not let in either.
        var personId = control.queryForObject("SELECT id FROM person WHERE phone = ?", UUID.class, owner.phone());
        control.update("INSERT INTO platform_operator (person_id) VALUES (?)", personId);
        mvc.perform(get("/api/v1/backoffice/overview").cookie(owner.session())).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/backoffice/overview")).andExpect(status().isUnauthorized());
    }

    @Test
    void anOperatorRecordsAPaymentOnceAndTheBusinessIsUpToDate() throws Exception {
        var operator = operator();
        mvc.perform(get("/api/v1/backoffice/me").cookie(operator.session())).andExpect(jsonPath("$.operator").value(true));
        var shop = registerBusiness();
        var today = LocalDate.now(ZoneId.of("America/Lima"));
        mvc.perform(get("/api/v1/backoffice/businesses/{id}", shop.businessId()).cookie(operator.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.business.status").value("TRIAL"))
                .andExpect(jsonPath("$.business.ownerPhone").value(shop.phone()))
                .andExpect(jsonPath("$.business.priceCents").value(4_900));

        var payment = "{\"requestId\":\"%s\",\"amountCents\":4900,\"method\":\"YAPE\",\"months\":1,\"reference\":\"123456\"}".formatted(UUID.randomUUID());
        for (var attempt = 0; attempt < 2; attempt++) {
            mvc.perform(signed(post("/api/v1/backoffice/businesses/{id}/payments", shop.businessId()), operator.session()).content(payment))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.business.status").value("ACTIVE"))
                    .andExpect(jsonPath("$.business.coveredUntil").value(today.plusMonths(1).toString()))
                    .andExpect(jsonPath("$.payments.length()").value(1));
        }
        assertThat(control.queryForObject("SELECT count(*) FROM audit_event WHERE action = 'backoffice.payment_recorded' AND target_id = ?",
                Integer.class, shop.businessId().toString())).isEqualTo(1);

        mvc.perform(signed(put("/api/v1/backoffice/businesses/{id}/terms", shop.businessId()), operator.session())
                        .content("{\"priceCents\":3900,\"note\":\"Precio de lanzamiento\"}"))
                .andExpect(jsonPath("$.business.priceCents").value(3_900))
                .andExpect(jsonPath("$.business.customPrice").value(true));
        mvc.perform(get("/api/v1/backoffice/businesses").param("query", shop.phone()).cookie(operator.session()))
                .andExpect(jsonPath("$.length()").value(1));
        mvc.perform(get("/api/v1/backoffice/overview").cookie(operator.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.collectedThisMonthCents").isNumber());
        // The owner of the shop is told where it stands; nobody can change that from the shop.
        mvc.perform(get("/api/v1/businesses/{id}/subscription", shop.businessId()).cookie(shop.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.paymentInstructions").isString());
        mvc.perform(signed(post("/api/v1/backoffice/businesses/{id}/payments", shop.businessId()), shop.session()).content(payment.replace("YAPE", "PLIN")))
                .andExpect(status().isNotFound());
    }

    @Test
    void aHeldBusinessKeepsItsDataAndComesBackWhenItPays() throws Exception {
        var operator = operator();
        var shop = registerBusiness();
        var cashier = worker(shop, "CASHIER");
        mvc.perform(signed(put("/api/v1/backoffice/businesses/{id}/hold", shop.businessId()), operator.session()).content("{\"reason\":\"No pagó noviembre\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.business.status").value("SUSPENDED"));
        mvc.perform(get("/api/v1/businesses/{id}/branches", shop.businessId()).cookie(shop.session()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("BUSINESS_ON_HOLD"));
        // While held, everyone in the business is told how to pay.
        mvc.perform(get("/api/v1/businesses/{id}/subscription", shop.businessId()).cookie(cashier))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUSPENDED"));

        mvc.perform(signed(post("/api/v1/backoffice/businesses/{id}/payments", shop.businessId()), operator.session())
                        .content("{\"requestId\":\"%s\",\"amountCents\":4900,\"method\":\"TRANSFER\",\"months\":1}".formatted(UUID.randomUUID())))
                .andExpect(jsonPath("$.business.status").value("ACTIVE"));
        mvc.perform(get("/api/v1/businesses/{id}/branches", shop.businessId()).cookie(shop.session())).andExpect(status().isOk());
        // Back to work, a cashier sees nothing about paying.
        mvc.perform(get("/api/v1/businesses/{id}/subscription", shop.businessId()).cookie(cashier)).andExpect(status().isNoContent());

        mvc.perform(signed(put("/api/v1/backoffice/businesses/{id}/hold", shop.businessId()), operator.session()).content("{\"reason\":\"Prueba\"}"))
                .andExpect(status().isOk());
        mvc.perform(signed(delete("/api/v1/backoffice/businesses/{id}/hold", shop.businessId()), operator.session()))
                .andExpect(jsonPath("$.business.status").value("ACTIVE"));
    }

    @Test
    void wrongPaymentsTermsAndHoldsAreRefused() throws Exception {
        var operator = operator();
        var shop = registerBusiness();
        var url = "/api/v1/backoffice/businesses/{id}/payments";
        var today = LocalDate.now(ZoneId.of("America/Lima"));
        for (var body : new String[] {
                "{\"requestId\":\"%s\",\"amountCents\":0,\"method\":\"YAPE\",\"months\":1}",
                "{\"requestId\":\"%s\",\"amountCents\":4900,\"method\":\"BITCOIN\",\"months\":1}",
                "{\"requestId\":\"%s\",\"amountCents\":4900,\"method\":\"YAPE\",\"months\":13}",
                "{\"requestId\":\"%s\",\"amountCents\":4900,\"method\":\"YAPE\",\"months\":1,\"paidOn\":\"" + today.plusDays(1) + "\"}",
                "{\"requestId\":\"%s\",\"amountCents\":4900,\"method\":\"YAPE\",\"months\":1,\"reference\":\"" + "9".repeat(61) + "\"}",
                "{\"amountCents\":4900,\"method\":\"YAPE\",\"months\":1}%s"}) {
            mvc.perform(signed(post(url, shop.businessId()), operator.session()).content(body.formatted(UUID.randomUUID().toString().substring(0, 36))))
                    .andExpect(status().isBadRequest());
        }
        mvc.perform(signed(put("/api/v1/backoffice/businesses/{id}/terms", shop.businessId()), operator.session()).content("{\"priceCents\":-1}"))
                .andExpect(status().isBadRequest());
        mvc.perform(signed(put("/api/v1/backoffice/businesses/{id}/terms", shop.businessId()), operator.session())
                        .content("{\"priceCents\":null,\"note\":\"" + "x".repeat(401) + "\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(signed(put("/api/v1/backoffice/businesses/{id}/hold", shop.businessId()), operator.session()).content("{\"reason\":\" \"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/backoffice/businesses/{id}", UUID.randomUUID()).cookie(operator.session())).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/backoffice/businesses").param("status", "TRIAL").cookie(operator.session()))
                .andExpect(status().isOk());
    }

    @Test
    void anOperatorTurnsExtrasOnAndSetsThePlatformTerms() throws Exception {
        var operator = operator();
        var shop = registerBusiness();
        mvc.perform(signed(put("/api/v1/backoffice/businesses/{id}/extras/ELECTRONIC_INVOICING", shop.businessId()), operator.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.extras[0]").value("ELECTRONIC_INVOICING"));
        mvc.perform(signed(delete("/api/v1/backoffice/businesses/{id}/extras/ELECTRONIC_INVOICING", shop.businessId()), operator.session()))
                .andExpect(jsonPath("$.extras.length()").value(0));

        mvc.perform(signed(put("/api/v1/backoffice/settings"), operator.session())
                        .content("{\"trialDays\":30,\"graceDays\":5,\"defaultPriceCents\":5900,\"paymentInstructions\":\"Yape al 987654321\"}"))
                .andExpect(status().isOk());
        mvc.perform(get("/api/v1/backoffice/businesses/{id}", shop.businessId()).cookie(operator.session()))
                .andExpect(jsonPath("$.business.priceCents").value(5_900))
                .andExpect(jsonPath("$.trialEnd").value(LocalDate.now(ZoneId.of("America/Lima")).plusDays(30).toString()));
        mvc.perform(signed(put("/api/v1/backoffice/settings"), operator.session())
                        .content("{\"trialDays\":15,\"graceDays\":7,\"defaultPriceCents\":4900,\"paymentInstructions\":\"Escríbenos para coordinar tu pago.\"}"))
                .andExpect(status().isOk());
        mvc.perform(signed(put("/api/v1/backoffice/settings"), operator.session())
                        .content("{\"trialDays\":500,\"graceDays\":7,\"defaultPriceCents\":4900,\"paymentInstructions\":\"x\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void operatorSetsBranches() throws Exception {
        var operator = operator();
        var shop = registerBusiness();

        mvc.perform(get("/api/v1/backoffice/businesses/{id}", shop.businessId()).cookie(operator.session()))
                .andExpect(jsonPath("$.branchesAllowed").value(1))
                .andExpect(jsonPath("$.branchesUsed").value(1));
        mvc.perform(signed(put("/api/v1/backoffice/businesses/{id}/branches", shop.businessId()), operator.session()).content("{\"branches\":3}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.branchesAllowed").value(3));
        mvc.perform(signed(put("/api/v1/backoffice/businesses/{id}/branches", shop.businessId()), shop.session()).content("{\"branches\":9}"))
                .andExpect(status().isNotFound());
    }

    @Test
    void cannotSetBelowBranchesInUse() throws Exception {
        var operator = operator();
        var shop = registerBusiness();
        mvc.perform(signed(put("/api/v1/backoffice/businesses/{id}/branches", shop.businessId()), operator.session()).content("{\"branches\":2}"))
                .andExpect(status().isOk());
        mvc.perform(signed(post("/api/v1/businesses/{id}/branches", shop.businessId()), shop.session()).content("{\"name\":\"Mercado\"}"))
                .andExpect(status().isCreated());

        mvc.perform(signed(put("/api/v1/backoffice/businesses/{id}/branches", shop.businessId()), operator.session()).content("{\"branches\":1}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("BRANCHES_IN_USE"));
    }
}
