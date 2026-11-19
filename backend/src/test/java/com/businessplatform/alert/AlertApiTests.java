package com.businessplatform.alert;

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
import org.springframework.test.web.servlet.ResultActions;

class AlertApiTests extends PlatformIntegrationTest {

    private static final String NEW_PASSWORD = "otra frase larga y segura";

    @Autowired
    private TenancyService tenancy;

    private record Item(String id, String presentationId, int priceCents) {

        String line(long quantity) {
            return "{\"productId\":\"%s\",\"presentationId\":\"%s\",\"quantity\":%d,\"seenPriceCents\":%d}".formatted(id, presentationId, quantity, priceCents);
        }
    }

    @Test
    void theOwnerSeesWhatNeedsAttentionAndWhereToFixIt() throws Exception {
        var owner = registerBusiness();
        var milk = item(owner, "Leche Gloria", 1_000, ",\"minimumStock\":5000", "\"quantity\":3000,\"totalCostCents\":1500");
        item(owner, "Yogurt", 300, ",\"tracking\":\"LOT\"", "\"quantity\":2000,\"totalCostCents\":400,\"lotCode\":\"L1\",\"expiresOn\":\"%s\"".formatted(inDays(10)));
        sell(owner, "{\"method\":\"YAPE\",\"walletConfirmed\":false}", milk.line(1000));
        var layaway = layaway(owner, milk);
        var jdbc = tenancy.open(owner.businessId()).jdbc();
        jdbc.execute("ALTER TABLE layaway DISABLE TRIGGER layaway_no_row_change");
        jdbc.update("UPDATE layaway SET due_on = current_date - 2 WHERE id = ?::uuid", layaway);
        jdbc.execute("ALTER TABLE layaway ENABLE TRIGGER layaway_no_row_change");

        alerts(owner.session(), owner)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.alerts[?(@.kind=='LOW_STOCK')].count").value(1))
                .andExpect(jsonPath("$.alerts[?(@.kind=='LOW_STOCK')].title").value("1 producto con poco stock"))
                .andExpect(jsonPath("$.alerts[?(@.kind=='LOW_STOCK')].detail").value("Leche Gloria"))
                .andExpect(jsonPath("$.alerts[?(@.kind=='LOW_STOCK')].link").value("/productos"))
                .andExpect(jsonPath("$.alerts[?(@.kind=='EXPIRING')].count").value(1))
                .andExpect(jsonPath("$.alerts[?(@.kind=='WALLET_PENDING')].count").value(1))
                .andExpect(jsonPath("$.alerts[?(@.kind=='LAYAWAY_OVERDUE')].count").value(1))
                .andExpect(jsonPath("$.alerts[?(@.kind=='NRUS_LIMIT')]").isEmpty());

        settings(owner.session(), owner, """
                {"lowStock":true,"expiring":true,"overdueCreditDays":30,"walletPending":true,"supplierDueDays":3,"layawayOverdue":true,
                 "workOrderLate":true,"nrusCategory":"ONE","dailySummaryHour":21}
                """).andExpect(status().isNoContent());
        for (var sale = 0; sale < 4; sale++) {
            sell(owner, "{\"method\":\"CASH\"}", item(owner, "Televisor " + sale, 100_000, "", "\"quantity\":1000").line(1000));
        }
        alerts(owner.session(), owner)
                .andExpect(jsonPath("$.alerts[?(@.kind=='NRUS_LIMIT')].title").value("Llevas S/ 4,010.00 de S/ 5,000.00 este mes"));
    }

    @Test
    void eachPersonSeesOnlyWhatTheirRoleCoversAndCanSilenceIt() throws Exception {
        var owner = registerBusiness();
        var milk = item(owner, "Leche Gloria", 1_000, ",\"minimumStock\":5000", "\"quantity\":3000,\"totalCostCents\":1500");
        sell(owner, "{\"method\":\"YAPE\",\"walletConfirmed\":false}", milk.line(1000));
        var cashier = worker(owner, "CASHIER");

        alerts(cashier, owner)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.alerts[?(@.kind=='LOW_STOCK')]").isEmpty())
                .andExpect(jsonPath("$.alerts[?(@.kind=='WALLET_PENDING')]").isEmpty());

        mvc.perform(signed(put("/api/v1/businesses/{id}/alert-mutes", owner.businessId()), owner.session()).content("{\"kind\":\"LOW_STOCK\",\"muted\":true}"))
                .andExpect(status().isNoContent());
        alerts(owner.session(), owner)
                .andExpect(jsonPath("$.alerts[?(@.kind=='LOW_STOCK')]").isEmpty())
                .andExpect(jsonPath("$.alerts[?(@.kind=='WALLET_PENDING')].count").value(1))
                .andExpect(jsonPath("$.muted[0]").value("LOW_STOCK"));
        mvc.perform(signed(put("/api/v1/businesses/{id}/alert-mutes", owner.businessId()), owner.session()).content("{\"kind\":\"LOW_STOCK\",\"muted\":false}"))
                .andExpect(status().isNoContent());

        settings(cashier, owner, "{\"lowStock\":false,\"expiring\":true,\"overdueCreditDays\":30,\"walletPending\":true,\"supplierDueDays\":3,\"layawayOverdue\":true,\"workOrderLate\":true}")
                .andExpect(status().isForbidden());
        settings(owner.session(), owner, "{\"lowStock\":false,\"expiring\":true,\"overdueCreditDays\":30,\"walletPending\":false,\"supplierDueDays\":3,\"layawayOverdue\":true,\"workOrderLate\":true,\"dailySummaryHour\":21}")
                .andExpect(status().isNoContent());
        alerts(owner.session(), owner).andExpect(jsonPath("$.alerts").isEmpty());
        mvc.perform(get("/api/v1/businesses/{id}/alert-settings", owner.businessId()).cookie(owner.session()))
                .andExpect(jsonPath("$.lowStock").value(false))
                .andExpect(jsonPath("$.dailySummaryHour").value(21))
                .andExpect(jsonPath("$.expiryAlertDays").value(90));
        settings(owner.session(), owner, "{\"lowStock\":true,\"expiring\":true,\"overdueCreditDays\":999,\"walletPending\":true,\"supplierDueDays\":3,\"layawayOverdue\":true,\"workOrderLate\":true}")
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/businesses/{id}/alerts", owner.businessId()).param("branchId", UUID.randomUUID().toString()).cookie(owner.session()))
                .andExpect(status().isNotFound());
    }

    private static String inDays(int days) {
        return LocalDate.now(ZoneId.of("America/Lima")).plusDays(days).toString();
    }

    private ResultActions alerts(Cookie session, Owner owner) throws Exception {
        return mvc.perform(get("/api/v1/businesses/{id}/alerts", owner.businessId()).param("branchId", branch(owner)).cookie(session));
    }

    private ResultActions settings(Cookie session, Owner owner, String body) throws Exception {
        return mvc.perform(signed(put("/api/v1/businesses/{id}/alert-settings", owner.businessId()), session).content(body));
    }

    private void sell(Owner owner, String payment, String... lines) throws Exception {
        mvc.perform(signed(post("/api/v1/businesses/{id}/sales", owner.businessId()), owner.session())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content("{\"branchId\":\"%s\",\"payment\":%s,\"lines\":[%s]}".formatted(branch(owner), payment, String.join(",", lines))))
                .andExpect(status().isCreated());
    }

    private String layaway(Owner owner, Item item) throws Exception {
        var created = mvc.perform(signed(post("/api/v1/businesses/{id}/layaways", owner.businessId()), owner.session())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content("{\"branchId\":\"%s\",\"customer\":{\"firstNames\":\"Juana\"},\"dueOn\":\"%s\",\"payment\":{\"method\":\"CASH\",\"amountCents\":100},\"lines\":[%s]}"
                                .formatted(branch(owner), inDays(1), item.line(1000))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(created, "$.id");
    }

    private Item item(Owner owner, String name, int priceCents, String extra, String opening) throws Exception {
        var created = mvc.perform(signed(post("/api/v1/businesses/{id}/products", owner.businessId()), owner.session())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content("""
                                {"kind":"PRODUCT","name":"%s","unit":"UNIT","requiresPrescription":false%s,
                                 "presentations":[{"name":"Unidad","factor":1000,"priceCents":%d}]}
                                """.formatted(name, extra.contains("tracking") ? extra : ",\"tracking\":\"NONE\"" + extra, priceCents)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        var id = JsonPath.<String>read(created, "$.id");
        mvc.perform(signed(post("/api/v1/businesses/{id}/stock-movements", owner.businessId()), owner.session())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content("{\"productId\":\"%s\",\"branchId\":\"%s\",\"action\":\"OPENING\",%s}".formatted(id, branch(owner), opening)))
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
