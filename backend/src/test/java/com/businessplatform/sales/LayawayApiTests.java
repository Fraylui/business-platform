package com.businessplatform.sales;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.hasSize;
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

class LayawayApiTests extends PlatformIntegrationTest {

    private static final String NEW_PASSWORD = "otra frase larga y segura";
    private static final String CASH = "{\"method\":\"CASH\"}";
    private static final String JUANA = "{\"firstNames\":\"Juana\",\"paternalSurname\":\"Mendoza\"}";

    @Autowired
    private TenancyService tenancy;

    private record Item(String id, String presentationId, int priceCents) {

        String line(long quantity, String extra) {
            return "{\"productId\":\"%s\",\"presentationId\":\"%s\",\"quantity\":%d,\"seenPriceCents\":%d%s}".formatted(id, presentationId, quantity, priceCents, extra);
        }
    }

    @Test
    void aLayawayHoldsTheGoodsUntilItIsPaidAndDelivered() throws Exception {
        var owner = registerBusiness();
        var soap = item(owner, "Jabón", "NONE", "", 500, "\"quantity\":10000,\"totalCostCents\":3000");
        var created = layaway(owner.session(), owner, JUANA, inDays(15), "{\"method\":\"CASH\",\"amountCents\":500}", soap.line(4000, ""))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value("SP-00000001"))
                .andExpect(jsonPath("$.customerName").value("Juana Mendoza"))
                .andExpect(jsonPath("$.totalCents").value(2_000))
                .andExpect(jsonPath("$.paidCents").value(500))
                .andExpect(jsonPath("$.status").value("OPEN"));
        var id = JsonPath.<String>read(created.andReturn().getResponse().getContentAsString(), "$.id");

        assertThat(stockOf(owner, soap)).isEqualTo(6_000);
        mvc.perform(signed(put("/api/v1/businesses/{id}/sale-settings", owner.businessId()), owner.session())
                        .content("{\"allowSaleWithoutStock\":false,\"defaultPaymentMethod\":\"CASH\"}"))
                .andExpect(status().isNoContent());
        mvc.perform(signed(post("/api/v1/businesses/{id}/sales", owner.businessId()), owner.session())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content("{\"branchId\":\"%s\",\"payment\":%s,\"lines\":[%s]}".formatted(branch(owner), CASH, soap.line(7000, ""))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INSUFFICIENT_STOCK"));

        act(owner.session(), owner, id, "delivery", "{}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("LAYAWAY_NOT_PAID"));
        act(owner.session(), owner, id, "payments", "{\"method\":\"CASH\",\"amountCents\":2000}")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("PAYMENT_EXCEEDS_BALANCE"));
        act(owner.session(), owner, id, "payments", "{\"method\":\"YAPE\",\"amountCents\":1500}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.paidCents").value(2_000))
                .andExpect(jsonPath("$.payments", hasSize(2)));
        mvc.perform(get("/api/v1/businesses/{id}/branches/{b}/cash-day", owner.businessId(), branch(owner)).cookie(owner.session()))
                .andExpect(jsonPath("$.expectedCashCents").value(500));

        act(owner.session(), owner, id, "delivery", "{}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("DELIVERED"))
                .andExpect(jsonPath("$.saleCode").value("CI-00000001"));
        assertThat(stockOf(owner, soap)).isEqualTo(6_000);
        mvc.perform(get("/api/v1/businesses/{id}/branches/{b}/sales", owner.businessId(), branch(owner)).cookie(owner.session()))
                .andExpect(jsonPath("$.summary.totalCents").value(2_000))
                .andExpect(jsonPath("$.sales[0].fromLayaway").value(true));
        mvc.perform(get("/api/v1/businesses/{id}/branches/{b}/cash-day", owner.businessId(), branch(owner)).cookie(owner.session()))
                .andExpect(jsonPath("$.expectedCashCents").value(500));
        act(owner.session(), owner, id, "delivery", "{}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("LAYAWAY_CLOSED"));
    }

    @Test
    void aCancelledLayawayReleasesTheGoodsAndGivesTheDepositBack() throws Exception {
        var owner = registerBusiness();
        var phone = item(owner, "Celular", "SERIAL", ",\"serialKind\":\"GENERIC\"", 50_000, "\"quantity\":2000,\"totalCostCents\":60000,\"serials\":[\"S-1\",\"S-2\"]");
        var cashier = worker(owner, "CASHIER");
        var first = layawayId(layaway(owner.session(), owner, JUANA, inDays(30), "{\"method\":\"CASH\",\"amountCents\":3000}", phone.line(1000, ",\"serials\":[\"S-1\"]")));
        var jdbc = tenancy.open(owner.businessId()).jdbc();
        assertThat(jdbc.queryForList("SELECT serial FROM stock_serial WHERE status = 'IN_STOCK'", String.class)).containsExactly("S-2");

        act(cashier, owner, first, "cancellation", "{\"reason\":\"Ya no lo quiere\"}").andExpect(status().isForbidden());
        act(owner.session(), owner, first, "cancellation", "{\"reason\":\"Ya no lo quiere\"}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.refundCents").value(3_000))
                .andExpect(jsonPath("$.refundMethod").value("CASH"));
        assertThat(jdbc.queryForList("SELECT serial FROM stock_serial WHERE status = 'IN_STOCK' ORDER BY serial", String.class)).containsExactly("S-1", "S-2");
        mvc.perform(get("/api/v1/businesses/{id}/products/{p}", owner.businessId(), phone.id()).cookie(owner.session()))
                .andExpect(jsonPath("$.stock").value(2_000))
                .andExpect(jsonPath("$.stockValueCents").value(60_000));
        mvc.perform(get("/api/v1/businesses/{id}/branches/{b}/cash-day", owner.businessId(), branch(owner)).cookie(owner.session()))
                .andExpect(jsonPath("$.refundsCents").value(3_000))
                .andExpect(jsonPath("$.expectedCashCents").value(0));
        act(owner.session(), owner, first, "payments", "{\"method\":\"CASH\",\"amountCents\":100}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("LAYAWAY_CLOSED"));

        var second = layawayId(layaway(owner.session(), owner, JUANA, inDays(30), "{\"method\":\"YAPE\",\"amountCents\":2000}", phone.line(1000, ",\"serials\":[\"S-2\"]")));
        act(owner.session(), owner, second, "cancellation", "{\"reason\":\"No vino a recogerlo\",\"refundCents\":0}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.refundCents").value(0));
    }

    @Test
    void aLayawayFollowsItsRulesAndKeepsItsHistory() throws Exception {
        var owner = registerBusiness();
        var soap = item(owner, "Jabón", "NONE", "", 500, "\"quantity\":10000,\"totalCostCents\":3000");
        var deposit = "{\"method\":\"CASH\",\"amountCents\":500}";

        layaway(owner.session(), owner, JUANA, inDays(-1), deposit, soap.line(1000, ""))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("INVALID_DUE_DATE"));
        layaway(owner.session(), owner, JUANA, inDays(10), "{\"method\":\"CASH\",\"amountCents\":0}", soap.line(1000, ""))
                .andExpect(status().isBadRequest());
        layaway(owner.session(), owner, JUANA, inDays(10), "{\"method\":\"CASH\",\"amountCents\":900}", soap.line(1000, ""))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("PAYMENT_EXCEEDS_BALANCE"));
        layaway(owner.session(), owner, "{\"firstNames\":\" \"}", inDays(10), deposit, soap.line(1000, ""))
                .andExpect(status().isUnprocessableContent());
        layaway(owner.session(), owner, JUANA, inDays(10), deposit, soap.line(20000, ""))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INSUFFICIENT_STOCK"));

        var id = layawayId(layaway(owner.session(), owner, JUANA, inDays(10), deposit, soap.line(2000, "")));
        var key = UUID.randomUUID().toString();
        for (var attempt = 0; attempt < 2; attempt++) {
            mvc.perform(signed(post("/api/v1/businesses/{id}/layaways/{l}/payments", owner.businessId(), id), owner.session())
                            .header("Idempotency-Key", key)
                            .content("{\"method\":\"CASH\",\"amountCents\":200}"))
                    .andExpect(status().isCreated());
        }
        mvc.perform(get("/api/v1/businesses/{id}/branches/{b}/layaways", owner.businessId(), branch(owner)).cookie(owner.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].code").value("SP-00000001"))
                .andExpect(jsonPath("$[0].paidCents").value(700))
                .andExpect(jsonPath("$[0].firstProductName").value("Jabón"))
                .andExpect(jsonPath("$[0].overdue").value(false));
        mvc.perform(get("/api/v1/businesses/{id}/layaways/{l}", owner.businessId(), id).cookie(owner.session()))
                .andExpect(jsonPath("$.lines[0].productName").value("Jabón"))
                .andExpect(jsonPath("$.lines[0].quantity").value(2_000))
                .andExpect(jsonPath("$.dueOn").value(inDays(10)));

        var jdbc = tenancy.open(owner.businessId()).jdbc();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM layaway_payment", Long.class)).isEqualTo(2);
        for (var table : List.of("layaway", "layaway_line", "layaway_payment")) {
            assertThatThrownBy(() -> jdbc.update("DELETE FROM " + table)).hasMessageContaining("append-only");
        }
        var cashier = worker(owner, "CASHIER");
        act(cashier, owner, id, "payments", "{\"method\":\"CASH\",\"amountCents\":100}").andExpect(status().isCreated());
        act(owner.session(), owner, id, "cancellation", "{\"reason\":\"Cambió de idea\"}").andExpect(status().isCreated());
        assertThatThrownBy(() -> jdbc.update("DELETE FROM layaway_close")).hasMessageContaining("append-only");
        assertThat(stockOf(owner, soap)).isEqualTo(10_000);
    }

    private static String inDays(int days) {
        return LocalDate.now(ZoneId.of("America/Lima")).plusDays(days).toString();
    }

    private ResultActions layaway(Cookie session, Owner owner, String customer, String dueOn, String payment, String... lines) throws Exception {
        var body = "{\"branchId\":\"%s\",\"customer\":%s,\"dueOn\":\"%s\",\"payment\":%s,\"lines\":[%s]}".formatted(
                branch(owner), customer, dueOn, payment, String.join(",", lines));
        return mvc.perform(signed(post("/api/v1/businesses/{id}/layaways", owner.businessId()), session)
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .content(body));
    }

    private static String layawayId(ResultActions created) throws Exception {
        return JsonPath.read(created.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
    }

    private ResultActions act(Cookie session, Owner owner, String layawayId, String action, String body) throws Exception {
        return mvc.perform(signed(post("/api/v1/businesses/{id}/layaways/{l}/" + action, owner.businessId(), layawayId), session)
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .content(body));
    }

    private Item item(Owner owner, String name, String tracking, String extra, int priceCents, String opening) throws Exception {
        var created = mvc.perform(signed(post("/api/v1/businesses/{id}/products", owner.businessId()), owner.session())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content("""
                                {"kind":"PRODUCT","name":"%s","unit":"UNIT","tracking":"%s","requiresPrescription":false%s,
                                 "presentations":[{"name":"Unidad","factor":1000,"priceCents":%d}]}
                                """.formatted(name, tracking, extra, priceCents)))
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
