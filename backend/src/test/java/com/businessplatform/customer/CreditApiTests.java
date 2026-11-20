package com.businessplatform.customer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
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

class CreditApiTests extends PlatformIntegrationTest {

    private static final String NEW_PASSWORD = "otra frase larga y segura";
    private static final String CASH = "{\"method\":\"CASH\"}";

    @Autowired
    private TenancyService tenancy;

    private record Item(String id, String presentationId, int priceCents) {

        String line(long quantity) {
            return "{\"productId\":\"%s\",\"presentationId\":\"%s\",\"quantity\":%d,\"seenPriceCents\":%d}".formatted(id, presentationId, quantity, priceCents);
        }
    }

    @Test
    void aSaleIsPaidInPartAndTheRestIsOwed() throws Exception {
        var owner = registerBusiness();
        var rice = item(owner, "Arroz", 1_000);
        var rosa = customer(owner, null);

        sell(owner.session(), owner, CASH, credit(rosa, 700), rice.line(1000))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.totalCents").value(1_000))
                .andExpect(jsonPath("$.payment.amountCents").value(300))
                .andExpect(jsonPath("$.credit.amountCents").value(700))
                .andExpect(jsonPath("$.credit.customerName").value("Rosa Quispe"))
                .andExpect(jsonPath("$.credit.balanceAfterCents").value(700));
        sell(owner.session(), owner, "{\"method\":\"YAPE\",\"walletConfirmed\":true}", credit(rosa, 1_000), rice.line(1000))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.payment.amountCents").value(0))
                .andExpect(jsonPath("$.credit.balanceAfterCents").value(1_700));

        balance(owner, rosa).andExpect(jsonPath("$.balanceCents").value(1_700));
        cashDay(owner).andExpect(jsonPath("$.expectedCashCents").value(300));
        daySales(owner)
                .andExpect(jsonPath("$.summary.totalCents").value(2_000))
                .andExpect(jsonPath("$.summary.creditCents").value(1_700));
    }

    @Test
    void theOwnerSeesWhoOwesMostFirstEvenBeyondTheFirstPage() throws Exception {
        var owner = registerBusiness();
        var rice = item(owner, "Arroz", 3_000);
        var ana = named(owner, "Ana");
        var beto = named(owner, "Beto");
        named(owner, "Carla");
        sell(owner.session(), owner, CASH, credit(ana, 500), rice.line(1000)).andExpect(status().isCreated());
        sell(owner.session(), owner, CASH, credit(beto, 2_000), rice.line(1000)).andExpect(status().isCreated());

        mvc.perform(get("/api/v1/businesses/{id}/customers", owner.businessId()).param("owing", "true").param("sort", "DEBT_HIGH").cookie(owner.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].displayName", contains("Beto Quispe", "Ana Quispe")));
        mvc.perform(get("/api/v1/businesses/{id}/customers", owner.businessId()).cookie(owner.session()))
                .andExpect(jsonPath("$[*].displayName", contains("Ana Quispe", "Beto Quispe", "Carla Quispe")));
    }

    @Test
    void goingPastTheLimitNeedsARoleThatCoversIt() throws Exception {
        var owner = registerBusiness();
        var phone = item(owner, "Celular", 100_000);
        var candy = item(owner, "Caramelo", 1_000);
        var rosa = customer(owner, 500L);
        var cashier = worker(owner, "CASHIER");

        sell(cashier, owner, CASH, credit(rosa, 1_000), candy.line(1000)).andExpect(status().isCreated());
        sell(cashier, owner, CASH, credit(rosa, 100_000), phone.line(1000))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CREDIT_LIMIT_EXCEEDED"));
        sell(worker(owner, "SERVICE_PROFESSIONAL"), owner, CASH, credit(rosa, 100), candy.line(1000))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CREDIT_FORBIDDEN"));
        sell(owner.session(), owner, CASH, credit(rosa, 100_000), phone.line(1000)).andExpect(status().isCreated());

        balance(owner, rosa).andExpect(jsonPath("$.balanceCents").value(101_000));
    }

    @Test
    void creditMustMakeSense() throws Exception {
        var owner = registerBusiness();
        var candy = item(owner, "Caramelo", 1_000);
        var rosa = customer(owner, null);

        sell(owner.session(), owner, CASH, credit(rosa, 1_500), candy.line(1000))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("INVALID_CREDIT"));
        sell(owner.session(), owner, CASH, credit(UUID.randomUUID().toString(), 500), candy.line(1000)).andExpect(status().isNotFound());
        mvc.perform(signed(put("/api/v1/businesses/{id}/capabilities", owner.businessId()), owner.session()).content("{\"enabled\":[]}"))
                .andExpect(status().isNoContent());
        sell(owner.session(), owner, CASH, credit(rosa, 500), candy.line(1000))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CREDIT_NOT_ENABLED"));

        balance(owner, rosa).andExpect(jsonPath("$.balanceCents").value(0));
    }

    @Test
    void paymentsLowerTheDebtAndReachTheRegister() throws Exception {
        var owner = registerBusiness();
        var rice = item(owner, "Arroz", 1_000);
        var rosa = customer(owner, null);
        sell(owner.session(), owner, CASH, credit(rosa, 1_000), rice.line(1000)).andExpect(status().isCreated());
        var key = UUID.randomUUID().toString();

        for (var attempt = 0; attempt < 2; attempt++) {
            pay(owner.session(), owner, rosa, key, "{\"branchId\":\"%s\",\"method\":\"CASH\",\"amountCents\":300}".formatted(branch(owner)))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.balanceCents").value(700));
        }
        pay(owner.session(), owner, rosa, UUID.randomUUID().toString(), "{\"branchId\":\"%s\",\"method\":\"CASH\",\"amountCents\":800}".formatted(branch(owner)))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("PAYMENT_EXCEEDS_DEBT"));
        cashDay(owner)
                .andExpect(jsonPath("$.expectedCashCents").value(300))
                .andExpect(jsonPath("$.collectionsByMethod[0].amountCents").value(300));

        pay(owner.session(), owner, rosa, UUID.randomUUID().toString(), "{\"branchId\":\"%s\",\"method\":\"YAPE\",\"amountCents\":700,\"note\":\"Pagó su hija\"}".formatted(branch(owner)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.balanceCents").value(0));

        balance(owner, rosa)
                .andExpect(jsonPath("$.balanceCents").value(0))
                .andExpect(jsonPath("$.owedSince").doesNotExist())
                .andExpect(jsonPath("$.movements", hasSize(3)))
                .andExpect(jsonPath("$.movements[0].type").value("PAYMENT"))
                .andExpect(jsonPath("$.movements[0].method").value("YAPE"))
                .andExpect(jsonPath("$.movements[0].note").value("Pagó su hija"))
                .andExpect(jsonPath("$.movements[0].balanceAfterCents").value(0))
                .andExpect(jsonPath("$.movements[2].type").value("CHARGE"))
                .andExpect(jsonPath("$.movements[2].saleCode").value("CI-00000001"));
        daySales(owner).andExpect(jsonPath("$.summary.collectedCents").value(1_000));
    }

    @Test
    void theOldestDebtIsPaidFirst() throws Exception {
        var owner = registerBusiness();
        var rice = item(owner, "Arroz", 1_000);
        var rosa = customer(owner, null);
        sell(owner.session(), owner, CASH, credit(rosa, 1_000), rice.line(1000)).andExpect(status().isCreated());
        sell(owner.session(), owner, CASH, credit(rosa, 1_000), rice.line(1000)).andExpect(status().isCreated());
        var first = tenancy.open(owner.businessId()).jdbc().queryForObject(
                "SELECT min(recorded_at) FROM customer_credit_movement WHERE type = 'CHARGE'", java.sql.Timestamp.class);

        balance(owner, rosa).andExpect(jsonPath("$.owedSince").value(first.toInstant().toString()));
        pay(owner.session(), owner, rosa, UUID.randomUUID().toString(), "{\"branchId\":\"%s\",\"method\":\"CASH\",\"amountCents\":1000}".formatted(branch(owner)))
                .andExpect(status().isCreated());

        var second = tenancy.open(owner.businessId()).jdbc().queryForObject(
                "SELECT max(recorded_at) FROM customer_credit_movement WHERE type = 'CHARGE'", java.sql.Timestamp.class);
        balance(owner, rosa).andExpect(jsonPath("$.owedSince").value(second.toInstant().toString()));
    }

    @Test
    void aWalletPaymentNobodySawWaitsForReview() throws Exception {
        var owner = registerBusiness();
        var rice = item(owner, "Arroz", 1_000);
        var rosa = customer(owner, null);
        sell(owner.session(), owner, CASH, credit(rosa, 1_000), rice.line(1000)).andExpect(status().isCreated());
        var cashier = worker(owner, "CASHIER");
        var wallet = "{\"branchId\":\"%s\",\"method\":\"%s\",\"amountCents\":%d%s}";
        var pending = "/api/v1/businesses/{id}/branches/{b}/credit-wallet-reviews";

        pay(cashier, owner, rosa, UUID.randomUUID().toString(), wallet.formatted(branch(owner), "YAPE", 400, ""))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.balanceCents").value(600));
        pay(cashier, owner, rosa, UUID.randomUUID().toString(), wallet.formatted(branch(owner), "PLIN", 100, ",\"walletConfirmed\":true"))
                .andExpect(jsonPath("$.balanceCents").value(500));

        var listed = mvc.perform(get(pending, owner.businessId(), branch(owner)).cookie(owner.session()))
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].customerName").value("Rosa Quispe"))
                .andExpect(jsonPath("$[0].method").value("YAPE"))
                .andExpect(jsonPath("$[0].amountCents").value(400))
                .andExpect(jsonPath("$[0].recordedByName").value("Luis Alberto Tineo"))
                .andReturn().getResponse().getContentAsString();
        var movementId = JsonPath.<String>read(listed, "$[0].movementId");
        var review = "/api/v1/businesses/{id}/credit-payments/{m}/wallet-review";
        balance(owner, rosa).andExpect(jsonPath("$.movements[1].walletConfirmed").value(false));

        mvc.perform(get(pending, owner.businessId(), branch(owner)).cookie(cashier)).andExpect(status().isForbidden());
        mvc.perform(signed(post(review, owner.businessId(), movementId), cashier).content("{\"received\":true}")).andExpect(status().isForbidden());
        mvc.perform(signed(post(review, owner.businessId(), movementId), owner.session()).content("{\"received\":false}"))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("NOTE_REQUIRED"));
        mvc.perform(signed(post(review, owner.businessId(), movementId), owner.session()).content("{\"received\":false,\"note\":\"No llegó al celular\"}"))
                .andExpect(status().isNoContent());
        mvc.perform(signed(post(review, owner.businessId(), movementId), owner.session()).content("{\"received\":true}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("WALLET_NOT_PENDING"));
        mvc.perform(signed(post(review, owner.businessId(), UUID.randomUUID()), owner.session()).content("{\"received\":true}")).andExpect(status().isNotFound());

        mvc.perform(get(pending, owner.businessId(), branch(owner)).cookie(owner.session())).andExpect(jsonPath("$", hasSize(0)));
        balance(owner, rosa)
                .andExpect(jsonPath("$.balanceCents").value(900))
                .andExpect(jsonPath("$.movements[0].type").value("REVERSAL"))
                .andExpect(jsonPath("$.movements[0].note").value("No llegó al celular"))
                .andExpect(jsonPath("$.movements[0].balanceAfterCents").value(900));
        search(owner, "rosa").andExpect(jsonPath("$[0].balanceCents").value(900));
    }

    @Test
    void aReceivedWalletPaymentStays() throws Exception {
        var owner = registerBusiness();
        var rice = item(owner, "Arroz", 1_000);
        var rosa = customer(owner, null);
        sell(owner.session(), owner, CASH, credit(rosa, 1_000), rice.line(1000)).andExpect(status().isCreated());
        var paid = pay(owner.session(), owner, rosa, UUID.randomUUID().toString(),
                        "{\"branchId\":\"%s\",\"method\":\"YAPE\",\"amountCents\":1000}".formatted(branch(owner)))
                .andReturn().getResponse().getContentAsString();

        mvc.perform(signed(post("/api/v1/businesses/{id}/credit-payments/{m}/wallet-review", owner.businessId(), JsonPath.<String>read(paid, "$.movementId")),
                        owner.session()).content("{\"received\":true}"))
                .andExpect(status().isNoContent());

        balance(owner, rosa)
                .andExpect(jsonPath("$.balanceCents").value(0))
                .andExpect(jsonPath("$.movements[0].walletConfirmed").value(true));
    }

    private ResultActions search(Owner owner, String text) throws Exception {
        return mvc.perform(get("/api/v1/businesses/{id}/customers", owner.businessId()).param("search", text).cookie(owner.session()));
    }

    @Test
    void theCreditLedgerCannotBeAltered() throws Exception {
        var owner = registerBusiness();
        var rice = item(owner, "Arroz", 1_000);
        var rosa = customer(owner, null);
        sell(owner.session(), owner, CASH, credit(rosa, 1_000), rice.line(1000)).andExpect(status().isCreated());
        var jdbc = tenancy.open(owner.businessId()).jdbc();

        assertThatThrownBy(() -> jdbc.update("UPDATE customer_credit_movement SET amount_cents = 1")).hasMessageContaining("append-only");
        assertThatThrownBy(() -> jdbc.update("DELETE FROM customer_credit_movement")).hasMessageContaining("append-only");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM customer_credit_movement", Long.class)).isEqualTo(1);
    }

    @Test
    void onlyWhoSellsReceivesPayments() throws Exception {
        var owner = registerBusiness();
        var stranger = registerBusiness();
        var rice = item(owner, "Arroz", 1_000);
        var rosa = customer(owner, null);
        sell(owner.session(), owner, CASH, credit(rosa, 1_000), rice.line(1000)).andExpect(status().isCreated());
        var body = "{\"branchId\":\"%s\",\"method\":\"CASH\",\"amountCents\":100}".formatted(branch(owner));

        pay(worker(owner, "WAREHOUSE"), owner, rosa, UUID.randomUUID().toString(), body).andExpect(status().isForbidden());
        pay(stranger.session(), owner, rosa, UUID.randomUUID().toString(), body).andExpect(status().isNotFound());
        pay(owner.session(), owner, rosa, UUID.randomUUID().toString(), "{\"branchId\":\"%s\",\"method\":\"CASH\",\"amountCents\":100}".formatted(UUID.randomUUID()))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/businesses/{id}/customers/{c}/credit", stranger.businessId(), rosa).cookie(stranger.session())).andExpect(status().isNotFound());
    }

    private static String credit(String customerId, long amountCents) {
        return "{\"customerId\":\"%s\",\"amountCents\":%d}".formatted(customerId, amountCents);
    }

    private ResultActions sell(Cookie session, Owner owner, String payment, String credit, String... lines) throws Exception {
        var body = "{\"branchId\":\"%s\",\"payment\":%s,\"credit\":%s,\"lines\":[%s]}".formatted(branch(owner), payment, credit, String.join(",", lines));
        return mvc.perform(signed(post("/api/v1/businesses/{id}/sales", owner.businessId()), session)
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .content(body));
    }

    private ResultActions pay(Cookie session, Owner owner, String customerId, String key, String body) throws Exception {
        return mvc.perform(signed(post("/api/v1/businesses/{id}/customers/{c}/payments", owner.businessId(), customerId), session)
                .header("Idempotency-Key", key)
                .content(body));
    }

    private ResultActions balance(Owner owner, String customerId) throws Exception {
        return mvc.perform(get("/api/v1/businesses/{id}/customers/{c}/credit", owner.businessId(), customerId).cookie(owner.session()))
                .andExpect(status().isOk());
    }

    private ResultActions cashDay(Owner owner) throws Exception {
        return mvc.perform(get("/api/v1/businesses/{id}/branches/{b}/cash-day", owner.businessId(), branch(owner)).cookie(owner.session()));
    }

    private ResultActions daySales(Owner owner) throws Exception {
        return mvc.perform(get("/api/v1/businesses/{id}/branches/{b}/sales", owner.businessId(), branch(owner)).cookie(owner.session()));
    }

    private String named(Owner owner, String firstNames) throws Exception {
        var created = mvc.perform(signed(post("/api/v1/businesses/{id}/customers", owner.businessId()), owner.session())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content("{\"name\":{\"firstNames\":\"%s\",\"paternalSurname\":\"Quispe\"}}".formatted(firstNames)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(created, "$.id");
    }

    private String customer(Owner owner, Long limit) throws Exception {
        var body = "{\"name\":{\"firstNames\":\"Rosa\",\"paternalSurname\":\"Quispe\"}%s}".formatted(limit == null ? "" : ",\"creditLimitCents\":" + limit);
        var created = mvc.perform(signed(post("/api/v1/businesses/{id}/customers", owner.businessId()), owner.session())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content(body))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(created, "$.id");
    }

    private Item item(Owner owner, String name, int priceCents) throws Exception {
        var created = mvc.perform(signed(post("/api/v1/businesses/{id}/products", owner.businessId()), owner.session())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content("""
                                {"kind":"PRODUCT","name":"%s","unit":"UNIT","tracking":"NONE","requiresPrescription":false,
                                 "presentations":[{"name":"Unidad","factor":1000,"priceCents":%d}]}
                                """.formatted(name, priceCents)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        var id = JsonPath.<String>read(created, "$.id");
        var detail = mvc.perform(get("/api/v1/businesses/{id}/products/{p}", owner.businessId(), id).cookie(owner.session()))
                .andReturn().getResponse().getContentAsString();
        mvc.perform(signed(post("/api/v1/businesses/{id}/stock-movements", owner.businessId()), owner.session())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content("{\"productId\":\"%s\",\"branchId\":\"%s\",\"action\":\"OPENING\",\"quantity\":100000}".formatted(id, branch(owner))))
                .andExpect(status().isCreated());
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
