package com.businessplatform.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.businessplatform.PlatformIntegrationTest;
import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

class ReportApiTests extends PlatformIntegrationTest {

    private static final String NEW_PASSWORD = "otra frase larga y segura";

    private record Item(String id, String presentationId, int priceCents) {

        String line(long quantity) {
            return "{\"productId\":\"%s\",\"presentationId\":\"%s\",\"quantity\":%d,\"seenPriceCents\":%d}".formatted(id, presentationId, quantity, priceCents);
        }
    }

    @Test
    void theReportsAddUpWithSalesAndReturns() throws Exception {
        var owner = registerBusiness();
        var soap = item(owner, "Jabón", 500, 10_000, 3_000);
        item(owner, "Velas", 200, 5_000, 500);
        var first = saleId(sell(owner, "{\"method\":\"CASH\"}", soap.line(3000)));
        sell(owner, "{\"method\":\"YAPE\",\"walletConfirmed\":true}", soap.line(1000));
        var line = JsonPath.<String>read(mvc.perform(get("/api/v1/businesses/{id}/sales/{s}", owner.businessId(), first).cookie(owner.session()))
                .andReturn().getResponse().getContentAsString(), "$.lines[0].id");
        mvc.perform(signed(post("/api/v1/businesses/{id}/sales/{s}/returns", owner.businessId(), first), owner.session())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content("{\"reason\":\"Vencido\",\"lines\":[{\"saleLineId\":\"%s\",\"quantity\":1000,\"destination\":\"DAMAGED\"}]}".formatted(line)))
                .andExpect(status().isCreated());

        report(owner.session(), owner, "summary", today(), today())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalCents").value(2_000))
                .andExpect(jsonPath("$.count").value(2))
                .andExpect(jsonPath("$.averageCents").value(1_000))
                .andExpect(jsonPath("$.returnsCents").value(500))
                .andExpect(jsonPath("$.netCents").value(1_500))
                .andExpect(jsonPath("$.grossProfitCents").value(2_000 - 1_200 - (500 - 300)))
                .andExpect(jsonPath("$.byMethod[?(@.method=='CASH')].amountCents").value(1_500))
                .andExpect(jsonPath("$.previous.totalCents").value(0));
        report(owner.session(), owner, "timeline", today(), today())
                .andExpect(jsonPath("$.days[0].day").value(today()))
                .andExpect(jsonPath("$.days[0].totalCents").value(2_000))
                .andExpect(jsonPath("$.hours.length()").value(24));
        report(owner.session(), owner, "top-products", today(), today())
                .andExpect(jsonPath("$[0].name").value("Jabón"))
                .andExpect(jsonPath("$[0].quantity").value(4_000))
                .andExpect(jsonPath("$[0].amountCents").value(2_000));
        report(owner.session(), owner, "people", today(), today())
                .andExpect(jsonPath("$[0].name").value("Ana María Quispe"))
                .andExpect(jsonPath("$[0].count").value(2))
                .andExpect(jsonPath("$[0].totalCents").value(2_000));
        mvc.perform(get("/api/v1/businesses/{id}/branches/{b}/reports/idle-products", owner.businessId(), branch(owner)).param("days", "30").cookie(owner.session()))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].name").value("Velas"))
                .andExpect(jsonPath("$[0].stock").value(5_000))
                .andExpect(jsonPath("$[0].valueCents").value(500));
    }

    @Test
    void eachRoleSeesOnlyWhatItMay() throws Exception {
        var owner = registerBusiness();
        var soap = item(owner, "Jabón", 500, 10_000, 3_000);
        sell(owner, "{\"method\":\"CASH\"}", soap.line(2000));
        var cashier = worker(owner, "CASHIER");
        var manager = worker(owner, "MANAGER");

        report(cashier, owner, "summary", today(), today())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.count").value(0))
                .andExpect(jsonPath("$.onlyMine").value(true))
                .andExpect(jsonPath("$.grossProfitCents").doesNotExist());
        report(manager, owner, "summary", today(), today())
                .andExpect(jsonPath("$.count").value(1))
                .andExpect(jsonPath("$.grossProfitCents").doesNotExist());
        mvc.perform(get("/api/v1/businesses/{id}/branches/{b}/reports/idle-products", owner.businessId(), branch(owner)).param("days", "30").cookie(cashier))
                .andExpect(status().isForbidden());
        report(owner.session(), owner, "summary", today(), LocalDate.parse(today()).plusDays(400).toString())
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("INVALID_PERIOD"));
        mvc.perform(get("/api/v1/businesses/{id}/branches/{b}/reports/summary", owner.businessId(), UUID.randomUUID())
                        .param("from", today()).param("to", today()).cookie(owner.session()))
                .andExpect(status().isNotFound());
    }

    @Test
    void reportsDownloadForExcel() throws Exception {
        var owner = registerBusiness();
        var soap = item(owner, "Jabón de tocador, \"suave\"", 550, 10_000, 3_000);
        sell(owner, "{\"method\":\"CASH\"}", soap.line(2000));
        var cashier = worker(owner, "CASHIER");

        var file = mvc.perform(get("/api/v1/businesses/{id}/branches/{b}/reports/sales/file", owner.businessId(), branch(owner))
                        .param("from", today()).param("to", today()).cookie(owner.session()))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "text/csv;charset=UTF-8"))
                .andExpect(header().string("Content-Disposition", "attachment; filename=\"ventas-%s-%s.csv\"".formatted(today(), today())))
                .andReturn().getResponse().getContentAsByteArray();
        var text = new String(file, StandardCharsets.UTF_8);
        assertThat(text).startsWith("﻿Fecha,Hora,Código,Vendedor,Medio de pago,Total (S/)");
        assertThat(text).contains("CI-00000001").contains(",11.00");
        var products = new String(mvc.perform(get("/api/v1/businesses/{id}/branches/{b}/reports/top-products/file", owner.businessId(), branch(owner))
                        .param("from", today()).param("to", today()).cookie(owner.session()))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
        assertThat(products).contains("\"Jabón de tocador, \"\"suave\"\"\",2,11.00");
        mvc.perform(get("/api/v1/businesses/{id}/branches/{b}/reports/sales/file", owner.businessId(), branch(owner))
                        .param("from", today()).param("to", today()).cookie(cashier))
                .andExpect(status().isForbidden());
    }

    @Test
    void lossesShowWhatLeftWithoutASaleAtCost() throws Exception {
        var owner = registerBusiness();
        var rice = item(owner, "Arroz Costeño 1 kg", 450, 10_000, 3_500);
        var milk = item(owner, "Leche Gloria", 420, 10_000, 3_000);
        stockOut(owner, rice.id(), "LOSS", 2_000);
        stockOut(owner, milk.id(), "EXPIRED", 1_000);
        sell(owner, "{\"method\":\"CASH\"}", rice.line(1_000));

        report(owner.session(), owner, "losses", today(), today())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.valueCents").value(1_000))
                .andExpect(jsonPath("$.previousValueCents").value(0))
                .andExpect(jsonPath("$.reasons.length()").value(2))
                .andExpect(jsonPath("$.reasons[0].reason").value("LOSS"))
                .andExpect(jsonPath("$.reasons[0].valueCents").value(700))
                .andExpect(jsonPath("$.products[0].name").value("Arroz Costeño 1 kg"))
                .andExpect(jsonPath("$.products[0].quantity").value(2_000))
                .andExpect(jsonPath("$.people[0].valueCents").value(1_000));

        report(worker(owner, "CASHIER"), owner, "losses", today(), today()).andExpect(status().isForbidden());
    }

    private void stockOut(Owner owner, String productId, String action, long quantity) throws Exception {
        mvc.perform(signed(post("/api/v1/businesses/{id}/stock-movements", owner.businessId()), owner.session())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content("{\"productId\":\"%s\",\"branchId\":\"%s\",\"action\":\"%s\",\"quantity\":%d}".formatted(productId, branch(owner), action, quantity)))
                .andExpect(status().isCreated());
    }

    private static String today() {
        return LocalDate.now(ZoneId.of("America/Lima")).toString();
    }

    private ResultActions report(Cookie session, Owner owner, String name, String from, String to) throws Exception {
        return mvc.perform(get("/api/v1/businesses/{id}/branches/{b}/reports/" + name, owner.businessId(), branch(owner))
                .param("from", from).param("to", to).cookie(session));
    }

    private ResultActions sell(Owner owner, String payment, String... lines) throws Exception {
        return mvc.perform(signed(post("/api/v1/businesses/{id}/sales", owner.businessId()), owner.session())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content("{\"branchId\":\"%s\",\"payment\":%s,\"lines\":[%s]}".formatted(branch(owner), payment, String.join(",", lines))))
                .andExpect(status().isCreated());
    }

    private static String saleId(ResultActions sold) throws Exception {
        return JsonPath.read(sold.andReturn().getResponse().getContentAsString(), "$.id");
    }

    private Item item(Owner owner, String name, int priceCents, long quantity, long costCents) throws Exception {
        var created = mvc.perform(signed(post("/api/v1/businesses/{id}/products", owner.businessId()), owner.session())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content("""
                                {"kind":"PRODUCT","name":"%s","unit":"UNIT","tracking":"NONE","requiresPrescription":false,
                                 "presentations":[{"name":"Unidad","factor":1000,"priceCents":%d}]}
                                """.formatted(name.replace("\"", "\\\""), priceCents)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        var id = JsonPath.<String>read(created, "$.id");
        mvc.perform(signed(post("/api/v1/businesses/{id}/stock-movements", owner.businessId()), owner.session())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content("{\"productId\":\"%s\",\"branchId\":\"%s\",\"action\":\"OPENING\",\"quantity\":%d,\"totalCostCents\":%d}".formatted(id, branch(owner), quantity, costCents)))
                .andExpect(status().isCreated());
        var detail = mvc.perform(get("/api/v1/businesses/{id}/products/{p}", owner.businessId(), id).cookie(owner.session()))
                .andReturn().getResponse().getContentAsString();
        return new Item(id, JsonPath.read(detail, "$.presentations[0].id"), priceCents);
    }

    private String branch(Owner owner) throws Exception {
        var branches = mvc.perform(get("/api/v1/businesses/{id}/branches", owner.businessId()).cookie(owner.session()))
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(branches, "$[0].id");
    }

    private Cookie worker(Owner owner, String template) throws Exception {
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
        return session;
    }
}
