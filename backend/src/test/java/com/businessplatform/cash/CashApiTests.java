package com.businessplatform.cash;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.businessplatform.PlatformIntegrationTest;
import com.businessplatform.tenancy.TenancyService;
import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;

class CashApiTests extends PlatformIntegrationTest {

    private static final String NEW_PASSWORD = "otra frase larga y segura";
    private static final String CASH = "{\"method\":\"CASH\"}";
    private static final String YAPE = "{\"method\":\"YAPE\"}";

    @Autowired
    private TenancyService tenancy;

    private record Service(String id, String presentationId, int priceCents) {}

    @Test
    void aBranchStartsControllingIncomeWithoutOpeningARegister() throws Exception {
        var owner = registerBusiness();
        var haircut = service(owner, 1_500);

        cashStatus(owner.session(), owner).andExpect(jsonPath("$.mode").value("INCOME_ONLY")).andExpect(jsonPath("$.sessionRequired").value(false));
        sell(owner.session(), owner, haircut, CASH).andExpect(status().isCreated());

        assertThat(count(owner, "cash_movement WHERE type = 'SALE' AND session_id IS NULL AND amount_cents = 1500")).isEqualTo(1);
        open(owner.session(), owner, "{\"openingCents\":0}").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CASH_SESSIONS_NOT_USED"));
    }

    @Test
    void aSharedRegisterAddsUpEveryoneAndClosesExactly() throws Exception {
        var owner = registerBusiness();
        var haircut = service(owner, 1_500);
        var cashier = worker(owner, "CASHIER");
        changeMode(owner, "SHARED").andExpect(status().isNoContent());

        sell(owner.session(), owner, haircut, CASH).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CASH_SESSION_REQUIRED"));
        assertThat(count(owner, "sale")).isZero();

        var sessionId = idOf(open(owner.session(), owner, "{\"openingCents\":10000}").andExpect(status().isCreated()));
        sell(owner.session(), owner, haircut, CASH).andExpect(status().isCreated());
        sell(cashier, owner, haircut, CASH).andExpect(status().isCreated());
        sell(cashier, owner, haircut, YAPE).andExpect(status().isCreated());
        move(owner.session(), owner, sessionId, "CASH_IN", 1_000, "Sencillo").andExpect(status().isCreated());
        move(cashier, owner, sessionId, "CASH_OUT", 500, "Compra de bolsas").andExpect(status().isCreated());

        close(owner.session(), owner, sessionId, "{\"countedCents\":13500}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CLOSED"))
                .andExpect(jsonPath("$.expectedCents").value(13_500))
                .andExpect(jsonPath("$.differenceCents").value(0))
                .andExpect(jsonPath("$.salesByMethod", hasSize(2)))
                .andExpect(jsonPath("$.cashInCents").value(1_000))
                .andExpect(jsonPath("$.cashOutCents").value(500));
    }

    @Test
    void aDifferenceMustBeExplainedAndAClosedRegisterStaysClosed() throws Exception {
        var owner = registerBusiness();
        changeMode(owner, "SHARED");
        var sessionId = idOf(open(owner.session(), owner, "{\"openingCents\":5000}"));

        close(owner.session(), owner, sessionId, "{\"countedCents\":4900}")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("CLOSING_NOTE_REQUIRED"));
        close(owner.session(), owner, sessionId, "{\"countedCents\":4900,\"note\":\"Faltó un sol\"}")
                .andExpect(jsonPath("$.differenceCents").value(-100))
                .andExpect(jsonPath("$.closingNote").value("Faltó un sol"));

        move(owner.session(), owner, sessionId, "CASH_IN", 100, "Tarde").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CASH_SESSION_CLOSED"));
        close(owner.session(), owner, sessionId, "{\"countedCents\":5000}").andExpect(status().isConflict());
        var jdbc = tenancy.open(owner.businessId()).jdbc();
        assertThatThrownBy(() -> jdbc.update("UPDATE cash_session SET counted_cents = 5000")).hasMessageContaining("append-only");
        assertThatThrownBy(() -> jdbc.update("DELETE FROM cash_session")).hasMessageContaining("append-only");
    }

    @Test
    void eachPersonAnswersForTheirOwnRegisterAndCountsWithoutSeeingTheExpectedAmount() throws Exception {
        var owner = registerBusiness();
        var haircut = service(owner, 1_500);
        var cashier = worker(owner, "CASHIER");
        changeMode(owner, "PER_USER");

        sell(cashier, owner, haircut, CASH).andExpect(status().isConflict());
        var ownerSession = idOf(open(owner.session(), owner, "{\"openingCents\":1000}"));
        var cashierSession = idOf(open(cashier, owner, "{\"openingCents\":2000}").andExpect(jsonPath("$.expectedCents").value(nullValue())));
        sell(cashier, owner, haircut, CASH).andExpect(status().isCreated());

        cashStatus(cashier, owner).andExpect(jsonPath("$.currentSession.id").value(cashierSession));
        move(cashier, owner, ownerSession, "CASH_IN", 100, "Ajeno").andExpect(status().isForbidden());
        close(cashier, owner, ownerSession, "{\"countedCents\":1000}").andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/businesses/{id}/cash-sessions/{s}", owner.businessId(), ownerSession).cookie(cashier)).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/businesses/{id}/cash-sessions/{s}", owner.businessId(), cashierSession).cookie(owner.session()))
                .andExpect(jsonPath("$.expectedCents").value(3_500));

        close(cashier, owner, cashierSession, "{\"countedCents\":3500}").andExpect(jsonPath("$.expectedCents").value(3_500));
        close(owner.session(), owner, ownerSession, "{\"countedCents\":1000}").andExpect(jsonPath("$.differenceCents").value(0));
    }

    @Test
    void severalRegistersWorkAtTheSameTimeButEachOnlyOnce() throws Exception {
        var owner = registerBusiness();
        var cashier = worker(owner, "CASHIER");
        changeMode(owner, "MULTIPLE");
        var second = idOf(register(owner, "Caja 2").andExpect(status().isCreated()));
        register(owner, "CAJA 2").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("REGISTER_NAME_TAKEN"));

        open(owner.session(), owner, "{\"openingCents\":0}").andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.code").value("REGISTER_REQUIRED"));
        open(owner.session(), owner, "{\"registerId\":\"%s\",\"openingCents\":0}".formatted(UUID.randomUUID())).andExpect(status().isNotFound());
        open(owner.session(), owner, "{\"registerId\":\"%s\",\"openingCents\":0}".formatted(second)).andExpect(status().isCreated());
        open(cashier, owner, "{\"registerId\":\"%s\",\"openingCents\":0}".formatted(second))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CASH_SESSION_ALREADY_OPEN"));
        cashStatus(owner.session(), owner).andExpect(jsonPath("$.registers", hasSize(2)));
    }

    @Test
    void theSameRegisterCannotBeOpenedTwiceAtOnce() throws Exception {
        var owner = registerBusiness();
        changeMode(owner, "SHARED");
        var first = worker(owner, "CASHIER");
        var second = worker(owner, "CASHIER");
        var attempts = new ArrayList<Callable<Integer>>();
        for (var session : List.of(owner.session(), first, second)) {
            attempts.add(() -> open(session, owner, "{\"openingCents\":0}").andReturn().getResponse().getStatus());
        }

        try (var pool = Executors.newFixedThreadPool(3)) {
            var statuses = new ArrayList<Integer>();
            for (var result : pool.invokeAll(attempts)) {
                statuses.add(result.get());
            }
            assertThat(statuses).filteredOn(code -> code == 201).hasSize(1);
            assertThat(statuses).filteredOn(code -> code == 409).hasSize(2);
        }
    }

    @Test
    void theModeOnlyChangesWithEveryRegisterClosedAndKeepsTheHistory() throws Exception {
        var owner = registerBusiness();
        var haircut = service(owner, 1_500);
        sell(owner.session(), owner, haircut, CASH);
        changeMode(owner, "SHARED").andExpect(status().isNoContent());
        var sessionId = idOf(open(owner.session(), owner, "{\"openingCents\":0}"));

        changeMode(owner, "INCOME_ONLY").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CASH_SESSIONS_OPEN"));
        close(owner.session(), owner, sessionId, "{\"countedCents\":0}");
        changeMode(owner, "INCOME_ONLY").andExpect(status().isNoContent());

        assertThat(count(owner, "cash_movement")).isEqualTo(1);
    }

    @Test
    void moreCashThanTheRegisterHoldsCannotBeWithdrawn() throws Exception {
        var owner = registerBusiness();
        changeMode(owner, "SHARED");
        var sessionId = idOf(open(owner.session(), owner, "{\"openingCents\":1000}"));

        move(owner.session(), owner, sessionId, "CASH_OUT", 1_001, "Pago").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("NOT_ENOUGH_CASH"));
        move(owner.session(), owner, sessionId, "CASH_OUT", 1_000, "Pago").andExpect(status().isCreated());
    }

    @Test
    void repeatingAMovementAfterALostConnectionDoesNotMoveMoneyTwice() throws Exception {
        var owner = registerBusiness();
        changeMode(owner, "SHARED");
        var sessionId = idOf(open(owner.session(), owner, "{\"openingCents\":1000}"));
        var key = UUID.randomUUID().toString();
        var body = "{\"type\":\"CASH_IN\",\"amountCents\":300,\"note\":\"Sencillo\"}";

        for (var attempt = 0; attempt < 2; attempt++) {
            mvc.perform(signed(post("/api/v1/businesses/{id}/cash-sessions/{s}/movements", owner.businessId(), sessionId), owner.session())
                            .header("Idempotency-Key", key)
                            .content(body))
                    .andExpect(status().isCreated());
        }

        assertThat(count(owner, "cash_movement WHERE type = 'CASH_IN'")).isEqualTo(1);
        mvc.perform(signed(post("/api/v1/businesses/{id}/cash-sessions/{s}/movements", owner.businessId(), sessionId), owner.session()).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_REQUIRED"));
    }

    @Test
    void moneyMovementsCanNeverBeAltered() throws Exception {
        var owner = registerBusiness();
        sell(owner.session(), owner, service(owner, 1_500), CASH);
        var jdbc = tenancy.open(owner.businessId()).jdbc();

        assertThatThrownBy(() -> jdbc.update("UPDATE cash_movement SET amount_cents = 1")).hasMessageContaining("append-only");
        assertThatThrownBy(() -> jdbc.update("DELETE FROM cash_movement")).hasMessageContaining("append-only");
        assertThatThrownBy(() -> jdbc.execute("TRUNCATE cash_movement")).hasMessageContaining("append-only");
    }

    @Test
    void onlyAllowedPeopleControlTheMoney() throws Exception {
        var owner = registerBusiness();
        var stranger = registerBusiness();
        var cashier = worker(owner, "CASHIER");
        changeMode(owner, "SHARED");
        var sessionId = idOf(open(owner.session(), owner, "{\"openingCents\":0}"));

        open(worker(owner, "WAREHOUSE"), owner, "{\"openingCents\":0}").andExpect(status().isForbidden());
        cashStatus(worker(owner, "READ_ONLY"), owner).andExpect(status().isForbidden());
        cashStatus(worker(owner, "ACCOUNTANT"), owner).andExpect(status().isOk());
        mvc.perform(signed(put("/api/v1/businesses/{id}/branches/{b}/cash-mode", owner.businessId(), branch(owner)), cashier).content("{\"mode\":\"PER_USER\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/businesses/{id}/cash-sessions/{s}", owner.businessId(), sessionId).cookie(stranger.session())).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/businesses/{id}/cash-sessions/{s}", stranger.businessId(), sessionId).cookie(stranger.session())).andExpect(status().isNotFound());
    }

    @Test
    void anUnknownBranchHasNoCash() throws Exception {
        var owner = registerBusiness();
        var unknown = UUID.randomUUID();

        mvc.perform(get("/api/v1/businesses/{id}/branches/{b}/cash-status", owner.businessId(), unknown).cookie(owner.session())).andExpect(status().isNotFound());
        mvc.perform(signed(put("/api/v1/businesses/{id}/branches/{b}/cash-mode", owner.businessId(), unknown), owner.session()).content("{\"mode\":\"SHARED\"}"))
                .andExpect(status().isNotFound());
        mvc.perform(signed(post("/api/v1/businesses/{id}/branches/{b}/cash-registers", owner.businessId(), unknown), owner.session())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content("{\"name\":\"Caja 2\"}"))
                .andExpect(status().isNotFound());
        mvc.perform(signed(post("/api/v1/businesses/{id}/branches/{b}/cash-sessions", owner.businessId(), unknown), owner.session())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content("{\"openingCents\":0}"))
                .andExpect(status().isNotFound());
    }

    private Service service(Owner owner, int priceCents) throws Exception {
        var created = mvc.perform(signed(post("/api/v1/businesses/{id}/products", owner.businessId()), owner.session())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content("""
                                {"kind":"SERVICE","name":"Corte %s","unit":"UNIT","tracking":"NONE","requiresPrescription":false,
                                 "presentations":[{"name":"Servicio","factor":1000,"priceCents":%d}]}
                                """.formatted(UUID.randomUUID(), priceCents)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        var id = JsonPath.<String>read(created, "$.id");
        var detail = mvc.perform(get("/api/v1/businesses/{id}/products/{p}", owner.businessId(), id).cookie(owner.session()))
                .andReturn().getResponse().getContentAsString();
        return new Service(id, JsonPath.read(detail, "$.presentations[0].id"), priceCents);
    }

    private ResultActions sell(Cookie session, Owner owner, Service item, String payment) throws Exception {
        var body = "{\"branchId\":\"%s\",\"payment\":%s,\"lines\":[{\"productId\":\"%s\",\"presentationId\":\"%s\",\"quantity\":1000,\"seenPriceCents\":%d}]}"
                .formatted(branch(owner), payment, item.id(), item.presentationId(), item.priceCents());
        return mvc.perform(signed(post("/api/v1/businesses/{id}/sales", owner.businessId()), session)
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .content(body));
    }

    @Test
    void theSimpleModeTellsHowMuchCashShouldBeThereWithoutOpeningARegister() throws Exception {
        var owner = registerBusiness();
        var haircut = service(owner, 1_500);
        dayMovement(owner.session(), owner, "{\"type\":\"FLOAT\",\"amountCents\":5000}").andExpect(status().isCreated());
        sell(owner.session(), owner, haircut, CASH).andExpect(status().isCreated());
        sell(owner.session(), owner, haircut, YAPE).andExpect(status().isCreated());
        dayMovement(owner.session(), owner, "{\"type\":\"EXPENSE\",\"amountCents\":500,\"note\":\"Bolsas\"}").andExpect(status().isCreated());

        cashDay(owner.session(), owner)
                .andExpect(jsonPath("$.floatCents").value(5_000))
                .andExpect(jsonPath("$.salesByMethod", hasSize(2)))
                .andExpect(jsonPath("$.expensesCents").value(500))
                .andExpect(jsonPath("$.expectedCashCents").value(6_000))
                .andExpect(jsonPath("$.lastCount").value(nullValue()));

        count(owner.session(), owner, "{\"countedCents\":5900,\"note\":\"Faltó un sol\"}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.expectedCents").value(6_000))
                .andExpect(jsonPath("$.differenceCents").value(-100))
                .andExpect(jsonPath("$.countedByName").value("Ana María Quispe"));
        count(owner.session(), owner, "{\"countedCents\":6000}").andExpect(jsonPath("$.differenceCents").value(0));
        cashDay(owner.session(), owner).andExpect(jsonPath("$.lastCount.countedCents").value(6_000));
    }

    @Test
    void anExpenseMustSayWhatItWasFor() throws Exception {
        var owner = registerBusiness();

        dayMovement(owner.session(), owner, "{\"type\":\"EXPENSE\",\"amountCents\":500}")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("NOTE_REQUIRED"));
    }

    @Test
    void aBranchWithRegistersKeepsItsMoneyInTheRegister() throws Exception {
        var owner = registerBusiness();
        changeMode(owner, "SHARED");

        dayMovement(owner.session(), owner, "{\"type\":\"FLOAT\",\"amountCents\":5000}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CASH_REGISTER_IN_USE"));
        count(owner.session(), owner, "{\"countedCents\":0}").andExpect(status().isConflict());
    }

    @Test
    void whoCountsWithoutPermissionToViewTheMoneyOnlySeesTheResultOfTheirCount() throws Exception {
        var owner = registerBusiness();
        var cashier = worker(owner, "CASHIER");
        dayMovement(owner.session(), owner, "{\"type\":\"FLOAT\",\"amountCents\":5000}");

        cashDay(cashier, owner).andExpect(jsonPath("$.expectedCashCents").value(nullValue())).andExpect(jsonPath("$.salesByMethod", hasSize(0)));
        count(cashier, owner, "{\"countedCents\":5000}").andExpect(jsonPath("$.differenceCents").value(0));
        dayMovement(worker(owner, "WAREHOUSE"), owner, "{\"type\":\"FLOAT\",\"amountCents\":100}").andExpect(status().isForbidden());
        assertThatThrownBy(() -> tenancy.open(owner.businessId()).jdbc().update("DELETE FROM cash_count")).hasMessageContaining("append-only");
    }

    private ResultActions cashDay(Cookie session, Owner owner) throws Exception {
        return mvc.perform(get("/api/v1/businesses/{id}/branches/{b}/cash-day", owner.businessId(), branch(owner)).cookie(session));
    }

    private ResultActions dayMovement(Cookie session, Owner owner, String body) throws Exception {
        return mvc.perform(signed(post("/api/v1/businesses/{id}/branches/{b}/cash-day-movements", owner.businessId(), branch(owner)), session)
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .content(body));
    }

    private ResultActions count(Cookie session, Owner owner, String body) throws Exception {
        return mvc.perform(signed(post("/api/v1/businesses/{id}/branches/{b}/cash-counts", owner.businessId(), branch(owner)), session)
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .content(body));
    }

    private ResultActions cashStatus(Cookie session, Owner owner) throws Exception {
        return mvc.perform(get("/api/v1/businesses/{id}/branches/{b}/cash-status", owner.businessId(), branch(owner)).cookie(session));
    }

    private ResultActions changeMode(Owner owner, String mode) throws Exception {
        return mvc.perform(signed(put("/api/v1/businesses/{id}/branches/{b}/cash-mode", owner.businessId(), branch(owner)), owner.session())
                .content("{\"mode\":\"%s\"}".formatted(mode)));
    }

    private ResultActions register(Owner owner, String name) throws Exception {
        return mvc.perform(signed(post("/api/v1/businesses/{id}/branches/{b}/cash-registers", owner.businessId(), branch(owner)), owner.session())
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .content("{\"name\":\"%s\"}".formatted(name)));
    }

    private ResultActions open(Cookie session, Owner owner, String body) throws Exception {
        return mvc.perform(signed(post("/api/v1/businesses/{id}/branches/{b}/cash-sessions", owner.businessId(), branch(owner)), session)
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .content(body));
    }

    private ResultActions move(Cookie session, Owner owner, String sessionId, String type, long amountCents, String note) throws Exception {
        return mvc.perform(signed(post("/api/v1/businesses/{id}/cash-sessions/{s}/movements", owner.businessId(), sessionId), session)
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .content("{\"type\":\"%s\",\"amountCents\":%d,\"note\":\"%s\"}".formatted(type, amountCents, note)));
    }

    private ResultActions close(Cookie session, Owner owner, String sessionId, String body) throws Exception {
        return mvc.perform(signed(post("/api/v1/businesses/{id}/cash-sessions/{s}/close", owner.businessId(), sessionId), session)
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .content(body));
    }

    private static String idOf(ResultActions response) throws Exception {
        return JsonPath.read(response.andReturn().getResponse().getContentAsString(), "$.id");
    }

    private long count(Owner owner, String source) {
        var total = tenancy.open(owner.businessId()).jdbc().queryForObject("SELECT count(*) FROM " + source, Long.class);
        return total == null ? 0 : total;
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
