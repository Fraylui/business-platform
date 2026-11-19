package com.businessplatform.sales;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.businessplatform.PlatformIntegrationTest;
import com.businessplatform.tenancy.TenancyService;
import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;

class ReturnApiTests extends PlatformIntegrationTest {

    private static final String NEW_PASSWORD = "otra frase larga y segura";
    private static final String CASH = "{\"method\":\"CASH\"}";

    @Autowired
    private TenancyService tenancy;

    private record Item(String id, String presentationId, int priceCents) {

        String line(long quantity, String extra) {
            return "{\"productId\":\"%s\",\"presentationId\":\"%s\",\"quantity\":%d,\"seenPriceCents\":%d%s}".formatted(id, presentationId, quantity, priceCents, extra);
        }
    }

    @Test
    void aSaleIsVoidedTheSameDayWithItsStockAndMoney() throws Exception {
        var owner = registerBusiness();
        var soap = item(owner, "Jabón", "NONE", "", 500, "\"quantity\":10000,\"totalCostCents\":3000");
        var float_ = dayMovement(owner, "{\"type\":\"FLOAT\",\"amountCents\":2000}");
        var sale = saleId(sell(owner.session(), owner, CASH, null, soap.line(3000, "")));

        undo(owner.session(), owner, sale, "void", "{\"reason\":\"Se marcó otro producto\"}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.kind").value("VOID"))
                .andExpect(jsonPath("$.totalCents").value(1_500))
                .andExpect(jsonPath("$.refundCents").value(1_500))
                .andExpect(jsonPath("$.refundMethod").value("CASH"));

        assertThat(stockOf(owner, soap)).isEqualTo(10_000);
        assertThat(float_).isTrue();
        mvc.perform(get("/api/v1/businesses/{id}/branches/{b}/cash-day", owner.businessId(), branch(owner)).cookie(owner.session()))
                .andExpect(jsonPath("$.refundsCents").value(1_500))
                .andExpect(jsonPath("$.expectedCashCents").value(2_000));
        mvc.perform(get("/api/v1/businesses/{id}/sales/{s}", owner.businessId(), sale).cookie(owner.session()))
                .andExpect(jsonPath("$.voided").value(true))
                .andExpect(jsonPath("$.returnedCents").value(1_500));
        undo(owner.session(), owner, sale, "void", "{\"reason\":\"Otra vez\"}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SALE_ALREADY_RETURNED"));
        mvc.perform(get("/api/v1/businesses/{id}/branches/{b}/sales", owner.businessId(), branch(owner)).cookie(owner.session()))
                .andExpect(jsonPath("$.sales[0].voided").value(true))
                .andExpect(jsonPath("$.sales[0].returnedCents").value(1_500))
                .andExpect(jsonPath("$.summary.returnsCents").value(1_500));
    }

    @Test
    void anOldSaleIsReturnedOnlyProductByProduct() throws Exception {
        var owner = registerBusiness();
        var soap = item(owner, "Jabón", "NONE", "", 500, "\"quantity\":10000,\"totalCostCents\":3000");
        var sale = saleId(sell(owner.session(), owner, CASH, null, soap.line(3000, "")));
        tenancy.open(owner.businessId()).jdbc().execute("ALTER TABLE sale DISABLE TRIGGER sale_no_row_change");
        tenancy.open(owner.businessId()).jdbc().update("UPDATE sale SET sold_at = sold_at - interval '2 days'");
        tenancy.open(owner.businessId()).jdbc().execute("ALTER TABLE sale ENABLE TRIGGER sale_no_row_change");

        undo(owner.session(), owner, sale, "void", "{\"reason\":\"Error\"}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("VOID_ONLY_SAME_DAY"));
        var lineId = lineOf(owner, sale);
        undo(owner.session(), owner, sale, "returns", returnBody(lineId, 1000, "SHELF", "No le gustó", "{\"method\":\"YAPE\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.kind").value("RETURN"))
                .andExpect(jsonPath("$.refundMethod").value("YAPE"))
                .andExpect(jsonPath("$.refundCents").value(500));
        undo(owner.session(), owner, sale, "returns", returnBody(lineId, 1000, "DAMAGED", "Llegó roto", null)).andExpect(status().isCreated());
        undo(owner.session(), owner, sale, "returns", returnBody(lineId, 2000, "SHELF", "Más", null))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("RETURN_EXCEEDS_SALE"));

        assertThat(stockOf(owner, soap)).isEqualTo(8_000);
        mvc.perform(get("/api/v1/businesses/{id}/sales/{s}", owner.businessId(), sale).cookie(owner.session()))
                .andExpect(jsonPath("$.voided").value(false))
                .andExpect(jsonPath("$.returnedCents").value(1_000))
                .andExpect(jsonPath("$.returns", hasSize(2)))
                .andExpect(jsonPath("$.returns[1].lines[0].destination").value("DAMAGED"));
    }

    @Test
    void whatWasOwedComesOffTheDebtFirst() throws Exception {
        var owner = registerBusiness();
        var rice = item(owner, "Arroz", "NONE", "", 1_000, "\"quantity\":10000");
        var rosa = customer(owner);
        var sale = saleId(sell(owner.session(), owner, CASH, "{\"customerId\":\"%s\",\"amountCents\":1500}".formatted(rosa), rice.line(2000, "")));

        undo(owner.session(), owner, sale, "returns", returnBody(lineOf(owner, sale), 1000, "SHELF", "Sobró", null))
                .andExpect(jsonPath("$.creditCents").value(1_000))
                .andExpect(jsonPath("$.refundCents").value(0));
        mvc.perform(get("/api/v1/businesses/{id}/customers/{c}/credit", owner.businessId(), rosa).cookie(owner.session()))
                .andExpect(jsonPath("$.balanceCents").value(500))
                .andExpect(jsonPath("$.movements[0].type").value("RETURN"));
        undo(owner.session(), owner, sale, "returns", returnBody(lineOf(owner, sale), 1000, "SHELF", "Todo", null))
                .andExpect(jsonPath("$.creditCents").value(500))
                .andExpect(jsonPath("$.refundCents").value(500));
    }

    @Test
    void lotsAndSerialsGoBackWhereTheyCameFrom() throws Exception {
        var owner = registerBusiness();
        var phone = item(owner, "Celular", "SERIAL", ",\"serialKind\":\"GENERIC\"", 50_000, "\"quantity\":2000,\"totalCostCents\":60000,\"serials\":[\"S-1\",\"S-2\"]");
        var sale = saleId(sell(owner.session(), owner, CASH, null, phone.line(2000, ",\"serials\":[\"S-1\",\"S-2\"]")));
        var lineId = lineOf(owner, sale);

        undo(owner.session(), owner, sale, "returns", """
                {"reason":"Falla","lines":[{"saleLineId":"%s","quantity":1000,"destination":"SHELF","serials":["S-9"]}]}
                """.formatted(lineId))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("SERIAL_NOT_SOLD"));
        undo(owner.session(), owner, sale, "returns", """
                {"reason":"Falla","lines":[{"saleLineId":"%s","quantity":1000,"destination":"SHELF","serials":["S-2"]}]}
                """.formatted(lineId))
                .andExpect(status().isCreated());

        var inStock = tenancy.open(owner.businessId()).jdbc().queryForList("SELECT serial FROM stock_serial WHERE status = 'IN_STOCK'", String.class);
        assertThat(inStock).containsExactly("S-2");
        mvc.perform(get("/api/v1/businesses/{id}/products/{p}", owner.businessId(), phone.id()).cookie(owner.session()))
                .andExpect(jsonPath("$.stock").value(1_000))
                .andExpect(jsonPath("$.stockValueCents").value(30_000));
    }

    @Test
    void onlyAllowedRolesUndoAndWithinTheirAmount() throws Exception {
        var owner = registerBusiness();
        var tv = item(owner, "Televisor", "NONE", "", 200_000, "\"quantity\":5000");
        var cashier = worker(owner, "CASHIER");
        var manager = worker(owner, "MANAGER");
        dayMovement(owner, "{\"type\":\"FLOAT\",\"amountCents\":500000}");
        var sale = saleId(sell(owner.session(), owner, CASH, null, tv.line(1000, "")));

        undo(cashier, owner, sale, "void", "{\"reason\":\"Error\"}").andExpect(status().isForbidden());
        undo(manager, owner, sale, "void", "{\"reason\":\"Error\"}")
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("VOID_LIMIT_EXCEEDED"));
        undo(owner.session(), owner, sale, "void", "{\"reason\":\" \"}").andExpect(status().isBadRequest());

        var key = UUID.randomUUID().toString();
        for (var attempt = 0; attempt < 2; attempt++) {
            mvc.perform(signed(post("/api/v1/businesses/{id}/sales/{s}/void", owner.businessId(), sale), owner.session())
                            .header("Idempotency-Key", key)
                            .content("{\"reason\":\"Error del cajero\"}"))
                    .andExpect(status().isCreated());
        }
        var jdbc = tenancy.open(owner.businessId()).jdbc();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM sale_return", Long.class)).isEqualTo(1);
        for (var table : List.of("sale_return", "sale_return_line")) {
            assertThatThrownBy(() -> jdbc.update("DELETE FROM " + table)).hasMessageContaining("append-only");
        }
    }

    @Test
    void moneyThatHasNotArrivedIsNeverGivenBack() throws Exception {
        var owner = registerBusiness();
        var soap = item(owner, "Jabón", "NONE", "", 500, "\"quantity\":10000,\"totalCostCents\":3000");
        var pending = saleId(sell(owner.session(), owner, "{\"method\":\"YAPE\",\"walletConfirmed\":false}", null, soap.line(2000, "")));

        undo(owner.session(), owner, pending, "void", "{\"reason\":\"Se equivocó\"}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("WALLET_PENDING"));
        mvc.perform(signed(post("/api/v1/businesses/{id}/sales/{s}/wallet-review", owner.businessId(), pending), owner.session())
                        .content("{\"received\":false,\"note\":\"No llegó\"}"))
                .andExpect(status().isOk());
        undo(owner.session(), owner, pending, "void", "{\"reason\":\"Se equivocó\"}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("WALLET_NOT_RECEIVED"));
        assertThat(stockOf(owner, soap)).isEqualTo(8_000);

        var arrived = saleId(sell(owner.session(), owner, "{\"method\":\"PLIN\",\"walletConfirmed\":false}", null, soap.line(1000, "")));
        mvc.perform(signed(post("/api/v1/businesses/{id}/sales/{s}/wallet-review", owner.businessId(), arrived), owner.session())
                        .content("{\"received\":true}"))
                .andExpect(status().isOk());
        undo(owner.session(), owner, arrived, "void", "{\"reason\":\"Se equivocó\"}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.refundMethod").value("PLIN"));
    }

    private static String returnBody(String lineId, long quantity, String destination, String reason, String refund) {
        return "{\"reason\":\"%s\",\"lines\":[{\"saleLineId\":\"%s\",\"quantity\":%d,\"destination\":\"%s\"}]%s}"
                .formatted(reason, lineId, quantity, destination, refund == null ? "" : ",\"refund\":" + refund);
    }

    private ResultActions undo(Cookie session, Owner owner, String saleId, String action, String body) throws Exception {
        return mvc.perform(signed(post("/api/v1/businesses/{id}/sales/{s}/" + action, owner.businessId(), saleId), session)
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .content(body));
    }

    private ResultActions sell(Cookie session, Owner owner, String payment, String credit, String... lines) throws Exception {
        var body = "{\"branchId\":\"%s\",\"payment\":%s%s,\"lines\":[%s]}".formatted(
                branch(owner), payment, credit == null ? "" : ",\"credit\":" + credit, String.join(",", lines));
        return mvc.perform(signed(post("/api/v1/businesses/{id}/sales", owner.businessId()), session)
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content(body))
                .andExpect(status().isCreated());
    }

    private static String saleId(ResultActions sold) throws Exception {
        return JsonPath.read(sold.andReturn().getResponse().getContentAsString(), "$.id");
    }

    private String lineOf(Owner owner, String saleId) throws Exception {
        var detail = mvc.perform(get("/api/v1/businesses/{id}/sales/{s}", owner.businessId(), saleId).cookie(owner.session()))
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(detail, "$.lines[0].id");
    }

    private boolean dayMovement(Owner owner, String body) throws Exception {
        mvc.perform(signed(post("/api/v1/businesses/{id}/branches/{b}/cash-day-movements", owner.businessId(), branch(owner)), owner.session())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content(body))
                .andExpect(status().isCreated());
        return true;
    }

    private String customer(Owner owner) throws Exception {
        var created = mvc.perform(signed(post("/api/v1/businesses/{id}/customers", owner.businessId()), owner.session())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content("{\"name\":{\"firstNames\":\"Rosa\"}}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(created, "$.id");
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
