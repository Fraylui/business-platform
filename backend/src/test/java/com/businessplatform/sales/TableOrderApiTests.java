package com.businessplatform.sales;

import static org.assertj.core.api.Assertions.assertThat;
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

class TableOrderApiTests extends PlatformIntegrationTest {

    @Autowired
    private TenancyService tenancy;

    private record Place(Owner owner, String branch, String table, String chicken, String soda) {}

    private Place place(String... abilities) throws Exception {
        var owner = registerBusiness();
        var jdbc = tenancy.open(owner.businessId()).jdbc();
        for (var ability : abilities) {
            jdbc.update("INSERT INTO business_capability (capability) VALUES (?) ON CONFLICT DO NOTHING", ability);
        }
        var branch = branch(owner);
        var tables = java.util.Arrays.asList(abilities).contains("TABLE_SERVICE")
                ? mvc.perform(get("/api/v1/businesses/{id}/branches/{b}/tables", owner.businessId(), branch).cookie(owner.session()))
                        .andReturn().getResponse().getContentAsString()
                : "[{\"id\":null}]";
        var chicken = product(owner, "Pollo a la brasa 1/4", 1_500);
        var soda = product(owner, "Gaseosa 500 ml", 300);
        stock(owner, soda, 10_000, 1_500);
        return new Place(owner, branch, JsonPath.read(tables, "$[0].id"), chicken, soda);
    }

    private Place place() throws Exception {
        return place("TABLE_SERVICE", "TAKEAWAY_ORDERS");
    }

    private ResultActions open(Place place, Cookie session, String body) throws Exception {
        return mvc.perform(signed(post("/api/v1/businesses/{id}/orders", place.owner().businessId()), session)
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .content(body));
    }

    private String openTable(Place place) throws Exception {
        var opened = open(place, place.owner().session(), "{\"branchId\":\"%s\",\"tableId\":\"%s\"}".formatted(place.branch(), place.table()))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(opened, "$.id");
    }

    private ResultActions round(Place place, Cookie session, String orderId, String... lines) throws Exception {
        return mvc.perform(signed(post("/api/v1/businesses/{id}/orders/{o}/rounds", place.owner().businessId(), orderId), session)
                .content("{\"lines\":[%s]}".formatted(String.join(",", lines))));
    }

    private static String dish(String productId, long quantity, String note) {
        return "{\"productId\":\"%s\",\"quantity\":%d%s}".formatted(productId, quantity, note == null ? "" : ",\"note\":\"" + note + "\"");
    }

    @Test
    void aTableHoldsOneOpenOrderAndTheRoundsReachTheKitchen() throws Exception {
        var place = place();
        var waiter = worker(place.owner(), "WAITER");
        var orderId = openTable(place);
        open(place, waiter, "{\"branchId\":\"%s\",\"tableId\":\"%s\"}".formatted(place.branch(), place.table()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TABLE_TAKEN"));

        round(place, waiter, orderId, dish(place.chicken(), 2_000, "sin ají"), dish(place.soda(), 2_000, null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("C-000001"))
                .andExpect(jsonPath("$.rounds").value(1))
                .andExpect(jsonPath("$.lines.length()").value(2))
                .andExpect(jsonPath("$.lines[0].note").value("sin ají"))
                .andExpect(jsonPath("$.openTotalCents").value(3_600));
        round(place, waiter, orderId, dish(place.soda(), 1_000, null)).andExpect(jsonPath("$.rounds").value(2));

        mvc.perform(get("/api/v1/businesses/{id}/branches/{b}/tables", place.owner().businessId(), place.branch()).cookie(waiter))
                .andExpect(jsonPath("$[0].status").value("OPEN"))
                .andExpect(jsonPath("$[0].orderId").value(orderId));

        var kitchen = worker(place.owner(), "KITCHEN");
        mvc.perform(get("/api/v1/businesses/{id}/branches/{b}/kitchen", place.owner().businessId(), place.branch()).cookie(kitchen))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].round").value(1))
                .andExpect(jsonPath("$[0].tableName").value("Mesa 1"))
                .andExpect(jsonPath("$[0].lines.length()").value(2));
        mvc.perform(get("/api/v1/businesses/{id}/branches/{b}/kitchen", place.owner().businessId(), place.branch()).cookie(waiter))
                .andExpect(status().isNotFound());

        for (var number : List.of(1, 2)) {
            mvc.perform(signed(post("/api/v1/businesses/{id}/orders/{o}/rounds/{r}/ready", place.owner().businessId(), orderId, number), kitchen))
                    .andExpect(status().isOk());
        }
        mvc.perform(get("/api/v1/businesses/{id}/branches/{b}/kitchen", place.owner().businessId(), place.branch()).cookie(kitchen))
                .andExpect(jsonPath("$.length()").value(0));
        mvc.perform(get("/api/v1/businesses/{id}/branches/{b}/tables", place.owner().businessId(), place.branch()).cookie(waiter))
                .andExpect(jsonPath("$[0].status").value("TO_CHARGE"));
    }

    @Test
    void concurrentRoundsKeepAllLines() throws Exception {
        var place = place();
        var orderId = openTable(place);
        var pool = Executors.newFixedThreadPool(2);
        try {
            var tasks = new ArrayList<Callable<Integer>>();
            for (var waiter = 0; waiter < 2; waiter++) {
                tasks.add(() -> round(place, place.owner().session(), orderId,
                        dish(place.chicken(), 1_000, null), dish(place.soda(), 1_000, null), dish(place.chicken(), 1_000, null))
                        .andReturn().getResponse().getStatus());
            }
            for (var result : pool.invokeAll(tasks)) {
                assertThat(result.get()).isEqualTo(200);
            }
        } finally {
            pool.shutdown();
        }
        mvc.perform(get("/api/v1/businesses/{id}/orders/{o}", place.owner().businessId(), orderId).cookie(place.owner().session()))
                .andExpect(jsonPath("$.lines.length()").value(6))
                .andExpect(jsonPath("$.rounds").value(2));
    }

    @Test
    void takeawayNumbersCountTheDayAndAskTheNameWhenTheBusinessWants() throws Exception {
        var place = place("TAKEAWAY_ORDERS");
        open(place, place.owner().session(), "{\"branchId\":\"%s\",\"takeaway\":true}".formatted(place.branch()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.takeawayNumber").value(1));
        open(place, place.owner().session(), "{\"branchId\":\"%s\",\"takeaway\":true,\"customerName\":\" Rosa \"}".formatted(place.branch()))
                .andExpect(jsonPath("$.takeawayNumber").value(2))
                .andExpect(jsonPath("$.customerName").value("Rosa"));
        mvc.perform(signed(put("/api/v1/businesses/{id}/food-settings", place.owner().businessId()), place.owner().session())
                        .content("{\"stockMoment\":\"ON_CHARGE\",\"splitBill\":true,\"openOrdersAtClose\":\"WARN\",\"takeawayName\":\"ALWAYS\"}"))
                .andExpect(status().isOk());
        open(place, place.owner().session(), "{\"branchId\":\"%s\",\"takeaway\":true}".formatted(place.branch()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CUSTOMER_NAME_REQUIRED"));
        // Without tables switched on, a table order is not possible.
        open(place, place.owner().session(), "{\"branchId\":\"%s\",\"tableId\":\"%s\"}".formatted(place.branch(), UUID.randomUUID()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("TABLES_NOT_ENABLED"));
        // The counter starts again the next day.
        tenancy.open(place.owner().businessId()).jdbc().update("UPDATE takeaway_counter SET day = day - 1");
        open(place, place.owner().session(), "{\"branchId\":\"%s\",\"takeaway\":true,\"customerName\":\"Luis\"}".formatted(place.branch()))
                .andExpect(jsonPath("$.takeawayNumber").value(1));
    }

    @Test
    void atTheKitchenMomentStockLeavesWithTheRoundAndComesBackIfNotCooked() throws Exception {
        var place = place();
        mvc.perform(signed(put("/api/v1/businesses/{id}/food-settings", place.owner().businessId()), place.owner().session())
                        .content("{\"stockMoment\":\"ON_KITCHEN\",\"splitBill\":true,\"openOrdersAtClose\":\"WARN\",\"takeawayName\":\"OPTIONAL\"}"))
                .andExpect(status().isOk());
        var orderId = openTable(place);
        var sent = round(place, place.owner().session(), orderId, dish(place.soda(), 3_000, null)).andExpect(status().isOk())
                .andExpect(jsonPath("$.lines[0].stockTaken").value(true))
                .andReturn().getResponse().getContentAsString();
        stockOf(place, place.soda()).andExpect(jsonPath("$.stock").value(7_000));
        var lineId = JsonPath.<String>read(sent, "$.lines[0].id");
        mvc.perform(signed(post("/api/v1/businesses/{id}/orders/{o}/lines/{l}/void", place.owner().businessId(), orderId, lineId), place.owner().session())
                        .content("{\"reason\":\"El cliente cambió de idea\",\"cooked\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lines[0].status").value("VOID"))
                .andExpect(jsonPath("$.status").value("VOID"));
        stockOf(place, place.soda()).andExpect(jsonPath("$.stock").value(10_000));
    }

    @Test
    void aReadyDishIsVoidedOnlyByWhoCanVoidSalesAndCookedStockStaysOut() throws Exception {
        var place = place();
        mvc.perform(signed(put("/api/v1/businesses/{id}/food-settings", place.owner().businessId()), place.owner().session())
                        .content("{\"stockMoment\":\"ON_KITCHEN\",\"splitBill\":true,\"openOrdersAtClose\":\"WARN\",\"takeawayName\":\"OPTIONAL\"}"))
                .andExpect(status().isOk());
        var orderId = openTable(place);
        var sent = round(place, place.owner().session(), orderId, dish(place.soda(), 1_000, null), dish(place.chicken(), 1_000, null))
                .andReturn().getResponse().getContentAsString();
        mvc.perform(signed(post("/api/v1/businesses/{id}/orders/{o}/rounds/1/ready", place.owner().businessId(), orderId), place.owner().session()))
                .andExpect(status().isOk());
        var lineId = JsonPath.<String>read(sent, "$.lines[0].id");
        var body = "{\"reason\":\"Se cayó al piso\",\"cooked\":true}";
        mvc.perform(signed(post("/api/v1/businesses/{id}/orders/{o}/lines/{l}/void", place.owner().businessId(), orderId, lineId), worker(place.owner(), "WAITER"))
                        .content(body))
                .andExpect(status().isForbidden());
        mvc.perform(signed(post("/api/v1/businesses/{id}/orders/{o}/lines/{l}/void", place.owner().businessId(), orderId, lineId), place.owner().session())
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("OPEN"));
        stockOf(place, place.soda()).andExpect(jsonPath("$.stock").value(9_000));
        lossesOf(place).andExpect(jsonPath("$.valueCents").value(150)).andExpect(jsonPath("$.reasons[0].reason").value("LOSS"));
        mvc.perform(signed(post("/api/v1/businesses/{id}/orders/{o}/lines/{l}/void", place.owner().businessId(), orderId, lineId), place.owner().session())
                        .content(body))
                .andExpect(status().isConflict());
    }

    @Test
    void aCookedDishVoidedBeforeTakingStockStillLeavesAsALoss() throws Exception {
        var place = place();
        var orderId = openTable(place);
        var sent = round(place, place.owner().session(), orderId, dish(place.soda(), 2_000, null)).andExpect(status().isOk())
                .andExpect(jsonPath("$.lines[0].stockTaken").value(false))
                .andReturn().getResponse().getContentAsString();
        var lineId = JsonPath.<String>read(sent, "$.lines[0].id");

        mvc.perform(signed(post("/api/v1/businesses/{id}/orders/{o}/lines/{l}/void", place.owner().businessId(), orderId, lineId), place.owner().session())
                        .content("{\"reason\":\"Salió frío\",\"cooked\":true}"))
                .andExpect(status().isOk());

        stockOf(place, place.soda()).andExpect(jsonPath("$.stock").value(8_000));
        lossesOf(place).andExpect(jsonPath("$.valueCents").value(300)).andExpect(jsonPath("$.products[0].quantity").value(2_000));
    }

    private ResultActions lossesOf(Place place) throws Exception {
        var today = java.time.LocalDate.now(java.time.ZoneId.of("America/Lima")).toString();
        return mvc.perform(get("/api/v1/businesses/{b}/branches/{br}/reports/losses", place.owner().businessId(), place.branch())
                .param("from", today).param("to", today).cookie(place.owner().session()));
    }

    @Test
    void anOrderMovesToAFreeTable() throws Exception {
        var place = place();
        var orderId = openTable(place);
        var tables = mvc.perform(get("/api/v1/businesses/{id}/branches/{b}/tables", place.owner().businessId(), place.branch()).cookie(place.owner().session()))
                .andReturn().getResponse().getContentAsString();
        var second = JsonPath.<String>read(tables, "$[1].id");
        mvc.perform(signed(post("/api/v1/businesses/{id}/orders/{o}/move", place.owner().businessId(), orderId), place.owner().session())
                        .content("{\"tableId\":\"%s\"}".formatted(second)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tableName").value("Mesa 2"));
        openTable(place);
        mvc.perform(signed(post("/api/v1/businesses/{id}/orders/{o}/move", place.owner().businessId(), orderId), place.owner().session())
                        .content("{\"tableId\":\"%s\"}".formatted(place.table())))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TABLE_TAKEN"));
    }

    @Test
    void anOrderOpenedByMistakeIsCancelledOnlyWhileItHasNoDishes() throws Exception {
        var place = place();
        var mistake = openTable(place);
        var cancel = "/api/v1/businesses/{id}/orders/{o}/cancel";

        mvc.perform(signed(post(cancel, place.owner().businessId(), mistake), place.owner().session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("VOID"));
        mvc.perform(signed(post(cancel, place.owner().businessId(), mistake), place.owner().session()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ORDER_CLOSED"));

        var served = openTable(place);
        round(place, place.owner().session(), served, dish(place.soda(), 1_000, null)).andExpect(status().isOk());
        mvc.perform(signed(post(cancel, place.owner().businessId(), served), place.owner().session()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ORDER_NOT_EMPTY"));
        mvc.perform(signed(post(cancel, place.owner().businessId(), served), worker(place.owner(), "WAREHOUSE")))
                .andExpect(status().isNotFound());
    }

    @Test
    void ordersOfAnotherBranchOrWithoutPermissionAreNotFound() throws Exception {
        var place = place();
        var orderId = openTable(place);
        mvc.perform(get("/api/v1/businesses/{id}/orders/{o}", place.owner().businessId(), orderId).cookie(worker(place.owner(), "WAREHOUSE")))
                .andExpect(status().isNotFound());
        round(place, worker(place.owner(), "ACCOUNTANT"), orderId, dish(place.soda(), 1_000, null)).andExpect(status().isNotFound());
        var other = registerBusiness();
        mvc.perform(get("/api/v1/businesses/{id}/orders/{o}", other.businessId(), orderId).cookie(other.session())).andExpect(status().isNotFound());
    }

    private ResultActions charge(Place place, Cookie session, String orderId, String lineIds) throws Exception {
        return mvc.perform(signed(post("/api/v1/businesses/{id}/orders/{o}/charge", place.owner().businessId(), orderId), session)
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .content("{%s\"payment\":{\"method\":\"CASH\"}}".formatted(lineIds == null ? "" : "\"lineIds\":[" + lineIds + "],")));
    }

    @Test
    void theWholeOrderIsChargedAsOneSaleAndClosesTheTable() throws Exception {
        var place = place();
        var orderId = openTable(place);
        round(place, place.owner().session(), orderId, dish(place.chicken(), 2_000, null), dish(place.soda(), 1_000, null)).andExpect(status().isOk());
        mvc.perform(get("/api/v1/businesses/{id}/orders/{o}/bill", place.owner().businessId(), orderId).cookie(place.owner().session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalCents").value(3_300))
                .andExpect(jsonPath("$.notice").value("Precuenta. No es comprobante de pago."));
        charge(place, place.owner().session(), orderId, null)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.sale.totalCents").value(3_300))
                .andExpect(jsonPath("$.order.status").value("CLOSED"))
                .andExpect(jsonPath("$.order.openTotalCents").value(0));
        stockOf(place, place.soda()).andExpect(jsonPath("$.stock").value(9_000));
        mvc.perform(get("/api/v1/businesses/{id}/branches/{b}/tables", place.owner().businessId(), place.branch()).cookie(place.owner().session()))
                .andExpect(jsonPath("$[0].status").value("FREE"));
        charge(place, place.owner().session(), orderId, null).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("ORDER_CLOSED"));
    }

    @Test
    void splitChargesEachLineOnce() throws Exception {
        var place = place();
        var orderId = openTable(place);
        var sent = round(place, place.owner().session(), orderId, dish(place.chicken(), 1_000, null), dish(place.chicken(), 1_000, null),
                dish(place.soda(), 2_000, null)).andReturn().getResponse().getContentAsString();
        List<String> lines = JsonPath.read(sent, "$.lines[*].id");
        var first = charge(place, place.owner().session(), orderId, "\"%s\",\"%s\"".formatted(lines.get(0), lines.get(2)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.sale.totalCents").value(2_100))
                .andExpect(jsonPath("$.order.status").value("OPEN"))
                .andExpect(jsonPath("$.order.openTotalCents").value(1_500))
                .andReturn().getResponse().getContentAsString();
        charge(place, place.owner().session(), orderId, "\"%s\"".formatted(lines.get(0)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("LINE_NOT_OPEN"));
        var second = charge(place, place.owner().session(), orderId, "\"%s\"".formatted(lines.get(1)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.order.status").value("CLOSED"))
                .andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<String>read(first, "$.sale.id")).isNotEqualTo(JsonPath.<String>read(second, "$.sale.id"));
        var charged = tenancy.open(place.owner().businessId()).jdbc().queryForObject(
                "SELECT sum(total_cents) FROM sale WHERE id IN (SELECT sale_id FROM table_order_line WHERE order_id = ?::uuid)", Long.class, orderId);
        assertThat(charged).isEqualTo(3_600);
    }

    @Test
    void aWaiterWithoutSalesCannotChargeAndTheBusinessMayForbidSplitting() throws Exception {
        var place = place();
        var orderId = openTable(place);
        var sent = round(place, place.owner().session(), orderId, dish(place.chicken(), 1_000, null), dish(place.soda(), 1_000, null))
                .andReturn().getResponse().getContentAsString();
        charge(place, worker(place.owner(), "WAITER"), orderId, null).andExpect(status().isForbidden());
        mvc.perform(signed(put("/api/v1/businesses/{id}/food-settings", place.owner().businessId()), place.owner().session())
                        .content("{\"stockMoment\":\"ON_CHARGE\",\"splitBill\":false,\"openOrdersAtClose\":\"WARN\",\"takeawayName\":\"OPTIONAL\"}"))
                .andExpect(status().isOk());
        charge(place, place.owner().session(), orderId, "\"%s\"".formatted(JsonPath.<String>read(sent, "$.lines[0].id")))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("SPLIT_NOT_ALLOWED"));
        charge(place, worker(place.owner(), "CASHIER"), orderId, null).andExpect(status().isCreated());
    }

    @Test
    void stockTakenAtTheKitchenIsNotTakenAgainAndReturnsToItsShelf() throws Exception {
        var place = place();
        mvc.perform(signed(put("/api/v1/businesses/{id}/food-settings", place.owner().businessId()), place.owner().session())
                        .content("{\"stockMoment\":\"ON_KITCHEN\",\"splitBill\":true,\"openOrdersAtClose\":\"WARN\",\"takeawayName\":\"OPTIONAL\"}"))
                .andExpect(status().isOk());
        var orderId = openTable(place);
        round(place, place.owner().session(), orderId, dish(place.soda(), 2_000, null)).andExpect(status().isOk());
        stockOf(place, place.soda()).andExpect(jsonPath("$.stock").value(8_000));
        var charged = charge(place, place.owner().session(), orderId, null).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        stockOf(place, place.soda()).andExpect(jsonPath("$.stock").value(8_000));
        var saleId = JsonPath.<String>read(charged, "$.sale.id");
        var lineId = JsonPath.<String>read(charged, "$.sale.lines[0].id");
        mvc.perform(signed(post("/api/v1/businesses/{id}/sales/{s}/returns", place.owner().businessId(), saleId), place.owner().session())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content("{\"reason\":\"Vino caliente\",\"lines\":[{\"saleLineId\":\"%s\",\"quantity\":1000,\"destination\":\"SHELF\"}]}".formatted(lineId)))
                .andExpect(status().isCreated());
        stockOf(place, place.soda()).andExpect(jsonPath("$.stock").value(9_000));
    }

    @Test
    void theBusinessMayKeepTheRegisterOpenWhileOrdersAreOpen() throws Exception {
        var place = place();
        mvc.perform(signed(put("/api/v1/businesses/{id}/branches/{b}/cash-mode", place.owner().businessId(), place.branch()), place.owner().session())
                        .content("{\"mode\":\"SHARED\"}"))
                .andExpect(status().isNoContent());
        var opened = mvc.perform(signed(post("/api/v1/businesses/{id}/branches/{b}/cash-sessions", place.owner().businessId(), place.branch()), place.owner().session())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content("{\"openingCents\":0}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        var sessionId = JsonPath.<String>read(opened, "$.id");
        openTable(place);
        mvc.perform(signed(put("/api/v1/businesses/{id}/food-settings", place.owner().businessId()), place.owner().session())
                        .content("{\"stockMoment\":\"ON_CHARGE\",\"splitBill\":true,\"openOrdersAtClose\":\"BLOCK\",\"takeawayName\":\"OPTIONAL\"}"))
                .andExpect(status().isOk());
        mvc.perform(signed(post("/api/v1/businesses/{id}/cash-sessions/{s}/close", place.owner().businessId(), sessionId), place.owner().session())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content("{\"countedCents\":0}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("OPEN_ORDERS"));
    }

    @Test
    void aSoldOutDishLeavesTheMenuOnlyForToday() throws Exception {
        var place = place();
        var waiter = worker(place.owner(), "WAITER");
        var soldOut = "/api/v1/businesses/{id}/branches/{b}/sold-out/{p}";
        mvc.perform(signed(put(soldOut, place.owner().businessId(), place.branch(), place.chicken()), waiter))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0]").value(place.chicken()));
        var orderId = openTable(place);
        round(place, waiter, orderId, dish(place.chicken(), 1_000, null))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SOLD_OUT_TODAY"));
        mvc.perform(get("/api/v1/businesses/{id}/branches/{b}/sale-catalog", place.owner().businessId(), place.branch()).cookie(place.owner().session())
                        .param("search", "Pollo"))
                .andExpect(jsonPath("$.items.length()").value(0));
        // Tomorrow it is back on its own.
        tenancy.open(place.owner().businessId()).jdbc().update("UPDATE sold_out_today SET day = day - 1");
        round(place, waiter, orderId, dish(place.chicken(), 1_000, null)).andExpect(status().isOk());
        mvc.perform(signed(put(soldOut, place.owner().businessId(), place.branch(), place.chicken()), waiter)).andExpect(status().isOk());
        mvc.perform(signed(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete(soldOut, place.owner().businessId(), place.branch(),
                        place.chicken()), waiter))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void reportsShowWhatEachWaiterServed() throws Exception {
        var place = place();
        var orderId = openTable(place);
        round(place, place.owner().session(), orderId, dish(place.chicken(), 2_000, null), dish(place.soda(), 1_000, null)).andExpect(status().isOk());
        charge(place, place.owner().session(), orderId, null).andExpect(status().isCreated());
        var today = java.time.LocalDate.now(java.time.ZoneId.of("America/Lima")).toString();
        mvc.perform(get("/api/v1/businesses/{id}/branches/{b}/reports/waiters", place.owner().businessId(), place.branch()).cookie(place.owner().session())
                        .param("from", today).param("to", today))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].orders").value(1))
                .andExpect(jsonPath("$[0].dishes").value(2))
                .andExpect(jsonPath("$[0].totalCents").value(3_300));
        mvc.perform(get("/api/v1/businesses/{id}/branches/{b}/reports/waiters", place.owner().businessId(), place.branch()).cookie(worker(place.owner(), "WAITER"))
                        .param("from", today).param("to", today))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    private ResultActions stockOf(Place place, String productId) throws Exception {
        return mvc.perform(get("/api/v1/businesses/{id}/products/{p}", place.owner().businessId(), productId).cookie(place.owner().session()));
    }

    private String product(Owner owner, String name, long priceCents) throws Exception {
        var created = mvc.perform(signed(post("/api/v1/businesses/{id}/products", owner.businessId()), owner.session())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content("""
                                {"kind":"PRODUCT","name":"%s","unit":"UNIT","tracking":"NONE","requiresPrescription":false,
                                 "presentations":[{"name":"Unidad","factor":1000,"priceCents":%d}]}
                                """.formatted(name, priceCents)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(created, "$.id");
    }

    private void stock(Owner owner, String productId, long quantity, long costCents) throws Exception {
        mvc.perform(signed(post("/api/v1/businesses/{id}/stock-movements", owner.businessId()), owner.session())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content("{\"productId\":\"%s\",\"branchId\":\"%s\",\"action\":\"OPENING\",\"quantity\":%d,\"totalCostCents\":%d}"
                                .formatted(productId, branch(owner), quantity, costCents)))
                .andExpect(status().isCreated());
    }
}
