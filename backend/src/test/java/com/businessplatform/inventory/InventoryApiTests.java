package com.businessplatform.inventory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.contains;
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
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;

class InventoryApiTests extends PlatformIntegrationTest {

    private static final String NEW_PASSWORD = "otra frase larga y segura";

    @Autowired
    private TenancyService tenancy;

    @Test
    void aProductCanBeCreatedAndFoundWithoutAccents() throws Exception {
        var owner = registerBusiness();
        create(owner, product("Azúcar rubia", "UNIT", "NONE", ""));

        mvc.perform(get("/api/v1/businesses/{id}/products", owner.businessId()).param("search", "AZUCAR").cookie(owner.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.items[0].name").value("Azúcar rubia"));
    }

    @Test
    void aBarcodeFindsTheProduct() throws Exception {
        var owner = registerBusiness();
        create(owner, """
                {"kind":"PRODUCT","name":"Gaseosa","unit":"UNIT","tracking":"NONE","minimumStock":0,"requiresPrescription":false,
                 "presentations":[{"name":"Botella","factor":1000,"priceCents":250,"barcode":"7751234567890"}]}
                """);

        mvc.perform(get("/api/v1/businesses/{id}/products", owner.businessId()).param("search", "7751234567890").cookie(owner.session()))
                .andExpect(jsonPath("$.items", hasSize(1)));
    }

    @Test
    void theSameProductAndBarcodeCannotBeRegisteredTwice() throws Exception {
        var owner = registerBusiness();
        var body = """
                {"kind":"PRODUCT","name":"%s","unit":"UNIT","tracking":"NONE","minimumStock":0,"requiresPrescription":false,
                 "presentations":[{"name":"Botella","factor":1000,"priceCents":250,"barcode":"7750000000001"}]}
                """;
        create(owner, body.formatted("Agua"));

        send(owner, body.formatted("AGUA")).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PRODUCT_NAME_TAKEN"));
        send(owner, body.formatted("Agua con gas")).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("BARCODE_TAKEN"));
    }

    @Test
    void repeatingACreationDoesNotDuplicateTheProduct() throws Exception {
        var owner = registerBusiness();
        var key = UUID.randomUUID().toString();
        var body = product("Fideos", "UNIT", "NONE", "");

        var first = mvc.perform(signed(post("/api/v1/businesses/{id}/products", owner.businessId()), owner.session()).header("Idempotency-Key", key).content(body))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        var second = mvc.perform(signed(post("/api/v1/businesses/{id}/products", owner.businessId()), owner.session()).header("Idempotency-Key", key).content(body))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();

        assertThat(second).isEqualTo(first);
    }

    @Test
    void creatingWithoutARetryKeyIsRejected() throws Exception {
        var owner = registerBusiness();

        mvc.perform(signed(post("/api/v1/businesses/{id}/products", owner.businessId()), owner.session()).content(product("Sal", "UNIT", "NONE", "")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_REQUIRED"));
    }

    @Test
    void stockFollowsEveryMovementAndKeepsItsValue() throws Exception {
        var owner = registerBusiness();
        var productId = create(owner, product("Arroz", "KILOGRAM", "NONE", ""));

        move(owner, productId, "\"action\":\"OPENING\",\"quantity\":10000,\"totalCostCents\":3000").andExpect(status().isCreated());
        move(owner, productId, "\"action\":\"PURCHASE\",\"quantity\":10000,\"totalCostCents\":5000").andExpect(jsonPath("$.stock").value(20000));
        move(owner, productId, "\"action\":\"LOSS\",\"quantity\":250").andExpect(jsonPath("$.stock").value(19750));

        detail(owner, productId).andExpect(jsonPath("$.stock").value(19750)).andExpect(jsonPath("$.stockValueCents").value(7900));
        mvc.perform(get("/api/v1/businesses/{id}/products/{p}/movements", owner.businessId(), productId).cookie(owner.session()))
                .andExpect(jsonPath("$.items", hasSize(3)))
                .andExpect(jsonPath("$.items[0].type").value("LOSS"))
                .andExpect(jsonPath("$.items[0].quantity").value(-250))
                .andExpect(jsonPath("$.items[0].valueCents").value(-100))
                .andExpect(jsonPath("$.items[0].balanceAfter").value(19750))
                .andExpect(jsonPath("$.items[0].actorName").value("Ana María Quispe"));
    }

    @Test
    void stockCannotGoBelowZero() throws Exception {
        var owner = registerBusiness();
        var productId = create(owner, product("Aceite", "UNIT", "NONE", ""));
        move(owner, productId, "\"action\":\"OPENING\",\"quantity\":1000").andExpect(status().isCreated());

        move(owner, productId, "\"action\":\"LOSS\",\"quantity\":1001")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INSUFFICIENT_STOCK"));
    }

    @Test
    void simultaneousExitsNeverOversell() throws Exception {
        var owner = registerBusiness();
        var productId = create(owner, product("Leche", "UNIT", "NONE", ""));
        var branchId = branch(owner);
        move(owner, productId, "\"action\":\"OPENING\",\"quantity\":3000").andExpect(status().isCreated());
        var attempts = new ArrayList<Callable<Integer>>();
        for (var index = 0; index < 8; index++) {
            attempts.add(() -> moveIn(owner, productId, branchId, "\"action\":\"LOSS\",\"quantity\":1000").andReturn().getResponse().getStatus());
        }

        var accepted = 0;
        try (var executor = Executors.newFixedThreadPool(8)) {
            for (var result : executor.invokeAll(attempts)) {
                accepted += result.get() == 201 ? 1 : 0;
            }
        }

        assertThat(accepted).isEqualTo(3);
        detail(owner, productId).andExpect(jsonPath("$.stock").value(0));
    }

    @Test
    void aRepeatedMovementCountsOnce() throws Exception {
        var owner = registerBusiness();
        var productId = create(owner, product("Huevo", "UNIT", "NONE", ""));
        var key = UUID.randomUUID().toString();
        var body = movement(productId, branch(owner), "\"action\":\"OPENING\",\"quantity\":5000");

        for (var attempt = 0; attempt < 2; attempt++) {
            mvc.perform(signed(post("/api/v1/businesses/{id}/stock-movements", owner.businessId()), owner.session()).header("Idempotency-Key", key).content(body))
                    .andExpect(status().isCreated());
        }

        detail(owner, productId).andExpect(jsonPath("$.stock").value(5000));
    }

    @Test
    void lotsLeaveByNearestExpiry() throws Exception {
        var owner = registerBusiness();
        var productId = create(owner, product("Paracetamol", "UNIT", "LOT", ""));
        var near = LocalDate.now().plusDays(20);
        var far = LocalDate.now().plusDays(400);
        move(owner, productId, "\"action\":\"OPENING\",\"quantity\":5000,\"lotCode\":\"B2\",\"expiresOn\":\"%s\"".formatted(far)).andExpect(status().isCreated());
        move(owner, productId, "\"action\":\"OPENING\",\"quantity\":5000,\"lotCode\":\"A1\",\"expiresOn\":\"%s\"".formatted(near)).andExpect(status().isCreated());

        move(owner, productId, "\"action\":\"LOSS\",\"quantity\":6000").andExpect(jsonPath("$.movements").value(2));

        detail(owner, productId)
                .andExpect(jsonPath("$.lots", hasSize(1)))
                .andExpect(jsonPath("$.lots[0].code").value("B2"))
                .andExpect(jsonPath("$.lots[0].quantity").value(4000));
    }

    @Test
    void aLotKeepsOneExpiryDateAndOnlyTheDateIsEnough() throws Exception {
        var owner = registerBusiness();
        var productId = create(owner, product("Yogur", "UNIT", "LOT", ""));
        var date = LocalDate.now().plusDays(10);

        move(owner, productId, "\"action\":\"OPENING\",\"quantity\":1000,\"expiresOn\":\"%s\"".formatted(date)).andExpect(status().isCreated());
        move(owner, productId, "\"action\":\"PURCHASE\",\"quantity\":1000,\"lotCode\":\"VENCE-%s\",\"expiresOn\":\"%s\"".formatted(date, date.plusDays(1)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("LOT_EXPIRY_MISMATCH"));
        move(owner, productId, "\"action\":\"OPENING\",\"quantity\":1000").andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.code").value("LOT_REQUIRED"));
    }

    @Test
    void productsCloseToExpiringAndLowOnStockAreFlagged() throws Exception {
        var owner = registerBusiness();
        var expiring = create(owner, product("Suero", "UNIT", "LOT", ""));
        var low = create(owner, product("Jabón", "UNIT", "NONE", ",\"minimumStock\":5000"));
        create(owner, product("Cuaderno", "UNIT", "NONE", ""));
        move(owner, expiring, "\"action\":\"OPENING\",\"quantity\":1000,\"expiresOn\":\"%s\"".formatted(LocalDate.now().plusDays(30))).andExpect(status().isCreated());
        move(owner, low, "\"action\":\"OPENING\",\"quantity\":5000").andExpect(status().isCreated());

        mvc.perform(get("/api/v1/businesses/{id}/inventory/summary", owner.businessId()).cookie(owner.session()))
                .andExpect(jsonPath("$.products").value(3))
                .andExpect(jsonPath("$.lowStock").value(1))
                .andExpect(jsonPath("$.expiring").value(1));
        mvc.perform(get("/api/v1/businesses/{id}/products", owner.businessId()).param("attention", "EXPIRING").cookie(owner.session()))
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.items[0].name").value("Suero"));

        mvc.perform(signed(put("/api/v1/businesses/{id}/inventory/settings", owner.businessId()), owner.session()).content("{\"expiryAlertDays\":7}"))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/businesses/{id}/inventory/summary", owner.businessId()).cookie(owner.session()))
                .andExpect(jsonPath("$.expiring").value(0))
                .andExpect(jsonPath("$.expiryAlertDays").value(7));
    }

    @Test
    void serialNumbersEnterAndLeaveOneByOne() throws Exception {
        var owner = registerBusiness();
        var productId = create(owner, product("Celular", "UNIT", "SERIAL", ",\"serialKind\":\"IMEI\""));

        move(owner, productId, "\"action\":\"OPENING\",\"quantity\":1000,\"serials\":[\"490154203237519\"]")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("INVALID_IMEI"));
        move(owner, productId, "\"action\":\"OPENING\",\"quantity\":2000,\"totalCostCents\":100001,\"serials\":[\"490154203237518\",\"356938035643809\"]")
                .andExpect(jsonPath("$.movements").value(2));
        move(owner, productId, "\"action\":\"PURCHASE\",\"quantity\":1000,\"serials\":[\"490154203237518\"]")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SERIAL_TAKEN"));
        move(owner, productId, "\"action\":\"LOSS\",\"quantity\":1000,\"serials\":[\"490154203237518\"]").andExpect(jsonPath("$.stock").value(1000));

        detail(owner, productId)
                .andExpect(jsonPath("$.serials", hasSize(1)))
                .andExpect(jsonPath("$.serials[0].serial").value("356938035643809"));
    }

    @Test
    void aPhysicalCountRecordsOnlyTheDifference() throws Exception {
        var owner = registerBusiness();
        var productId = create(owner, product("Azúcar", "KILOGRAM", "NONE", ""));
        move(owner, productId, "\"action\":\"OPENING\",\"quantity\":10000,\"totalCostCents\":3000").andExpect(status().isCreated());

        move(owner, productId, "\"action\":\"COUNT\",\"quantity\":10000").andExpect(jsonPath("$.movements").value(0));
        move(owner, productId, "\"action\":\"COUNT\",\"quantity\":9000").andExpect(jsonPath("$.stock").value(9000));
        move(owner, productId, "\"action\":\"COUNT\",\"quantity\":9500").andExpect(jsonPath("$.stock").value(9500));

        mvc.perform(get("/api/v1/businesses/{id}/products/{p}/movements", owner.businessId(), productId).cookie(owner.session()))
                .andExpect(jsonPath("$.items[0].type").value("COUNT_GAIN"))
                .andExpect(jsonPath("$.items[1].type").value("COUNT_LOSS"));
    }

    @Test
    void anAdjustmentNeedsAReasonAndServicesHaveNoStock() throws Exception {
        var owner = registerBusiness();
        var productId = create(owner, product("Pan", "UNIT", "NONE", ""));
        move(owner, productId, "\"action\":\"ADJUSTMENT_IN\",\"quantity\":1000")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("NOTE_REQUIRED"));

        var service = create(owner, product("Corte", "UNIT", "NONE", "").replace("\"PRODUCT\"", "\"SERVICE\""));
        move(owner, service, "\"action\":\"OPENING\",\"quantity\":1000").andExpect(jsonPath("$.code").value("NOT_STOCKED"));
    }

    @Test
    void theLedgerCannotBeEditedOrErased() throws Exception {
        var owner = registerBusiness();
        var productId = create(owner, product("Vela", "UNIT", "NONE", ""));
        move(owner, productId, "\"action\":\"OPENING\",\"quantity\":1000").andExpect(status().isCreated());
        var jdbc = tenancy.open(owner.businessId()).jdbc();

        assertThatThrownBy(() -> jdbc.update("UPDATE stock_movement SET quantity = 9000")).hasMessageContaining("append-only");
        assertThatThrownBy(() -> jdbc.update("DELETE FROM stock_movement")).hasMessageContaining("append-only");
    }

    @Test
    void theBalanceAlwaysEqualsTheSumOfTheLedger() throws Exception {
        var owner = registerBusiness();
        var productId = create(owner, product("Café", "KILOGRAM", "NONE", ""));
        move(owner, productId, "\"action\":\"OPENING\",\"quantity\":7000,\"totalCostCents\":10001").andExpect(status().isCreated());
        for (var step = 0; step < 5; step++) {
            move(owner, productId, "\"action\":\"LOSS\",\"quantity\":333").andExpect(status().isCreated());
        }
        var jdbc = tenancy.open(owner.businessId()).jdbc();

        var ledger = jdbc.queryForMap("SELECT sum(quantity) AS quantity, sum(value_cents) AS value FROM stock_movement");
        var balance = jdbc.queryForMap("SELECT sum(quantity) AS quantity, sum(value_cents) AS value FROM stock_balance");

        assertThat(ledger.get("quantity").toString()).isEqualTo(balance.get("quantity").toString());
        assertThat(ledger.get("value").toString()).isEqualTo(balance.get("value").toString());
    }

    @Test
    void aStaleEditIsRejectedAndHistoryProtectsHowAProductIsControlled() throws Exception {
        var owner = registerBusiness();
        var productId = create(owner, product("Galleta", "UNIT", "NONE", ""));
        move(owner, productId, "\"action\":\"OPENING\",\"quantity\":1000").andExpect(status().isCreated());

        update(owner.session(), owner.businessId(), productId, 9, product("Galleta", "UNIT", "NONE", ""))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PRODUCT_CHANGED"));
        update(owner.session(), owner.businessId(), productId, 1, product("Galleta", "UNIT", "LOT", ""))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PRODUCT_HAS_HISTORY"));
        update(owner.session(), owner.businessId(), productId, 1, product("Galleta soda", "UNIT", "NONE", "")).andExpect(status().isNoContent());
        detail(owner, productId).andExpect(jsonPath("$.name").value("Galleta soda")).andExpect(jsonPath("$.version").value(2));
    }

    @Test
    void everyPriceChangeRemembersWhoMadeIt() throws Exception {
        var owner = registerBusiness();
        var productId = create(owner, product("Cerveza", "UNIT", "NONE", ""));
        var presentation = JsonPath.<String>read(detail(owner, productId).andReturn().getResponse().getContentAsString(), "$.presentations[0].id");
        var body = """
                {"kind":"PRODUCT","name":"Cerveza","unit":"UNIT","tracking":"NONE","minimumStock":0,"requiresPrescription":false,
                 "presentations":[{"id":"%s","name":"Unidad","factor":1000,"priceCents":700}]}
                """.formatted(presentation);

        update(owner.session(), owner.businessId(), productId, 1, body).andExpect(status().isNoContent());

        var change = tenancy.open(owner.businessId()).jdbc().queryForMap(
                "SELECT old_price_cents, new_price_cents FROM product_price_change ORDER BY id DESC LIMIT 1");
        assertThat(change.get("old_price_cents")).isEqualTo(150L);
        assertThat(change.get("new_price_cents")).isEqualTo(700L);
    }

    @Test
    void aProductWithStockCannotBeArchived() throws Exception {
        var owner = registerBusiness();
        var productId = create(owner, product("Lapicero", "UNIT", "NONE", ""));
        move(owner, productId, "\"action\":\"OPENING\",\"quantity\":1000").andExpect(status().isCreated());
        var archive = "/api/v1/businesses/{id}/products/{p}/archive";

        mvc.perform(signed(post(archive, owner.businessId(), productId), owner.session())).andExpect(jsonPath("$.code").value("PRODUCT_HAS_STOCK"));
        move(owner, productId, "\"action\":\"LOSS\",\"quantity\":1000").andExpect(status().isCreated());
        mvc.perform(signed(post(archive, owner.businessId(), productId), owner.session())).andExpect(status().isNoContent());

        mvc.perform(get("/api/v1/businesses/{id}/products", owner.businessId()).cookie(owner.session())).andExpect(jsonPath("$.items", hasSize(0)));
        move(owner, productId, "\"action\":\"OPENING\",\"quantity\":1000").andExpect(jsonPath("$.code").value("PRODUCT_ARCHIVED"));
    }

    @Test
    void longListsArriveInPages() throws Exception {
        var owner = registerBusiness();
        for (var name : List.of("Alfa", "Beta", "Gamma")) {
            create(owner, product(name, "UNIT", "NONE", ""));
        }

        var first = mvc.perform(get("/api/v1/businesses/{id}/products", owner.businessId()).param("limit", "2").cookie(owner.session()))
                .andExpect(jsonPath("$.items", hasSize(2)))
                .andReturn().getResponse().getContentAsString();

        mvc.perform(get("/api/v1/businesses/{id}/products", owner.businessId()).param("cursor", JsonPath.<String>read(first, "$.nextCursor")).cookie(owner.session()))
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.items[0].name").value("Gamma"))
                .andExpect(jsonPath("$.nextCursor").doesNotExist());
    }

    @Test
    void theListSortsByPriceOrStockAndKeepsTheOrderAcrossPages() throws Exception {
        var owner = registerBusiness();
        var prices = new int[] {900, 150, 4500, 2500};
        var stocks = new int[] {30, 2, 12, 0};
        var names = List.of("Arroz", "Bolsa", "Cerveza", "Detergente");
        for (var index = 0; index < names.size(); index += 1) {
            var id = create(owner, """
                    {"kind":"PRODUCT","name":"%s","unit":"UNIT","tracking":"NONE","requiresPrescription":false,
                     "presentations":[{"name":"Unidad","factor":1000,"priceCents":%d}]}
                    """.formatted(names.get(index), prices[index]));
            if (stocks[index] > 0) {
                move(owner, id, "\"action\":\"OPENING\",\"quantity\":%d,\"totalCostCents\":100".formatted(stocks[index] * 1000))
                        .andExpect(status().isCreated());
            }
        }

        var first = mvc.perform(get("/api/v1/businesses/{id}/products", owner.businessId())
                        .param("sort", "PRICE_HIGH").param("limit", "2").cookie(owner.session()))
                .andExpect(jsonPath("$.items[*].name", contains("Cerveza", "Detergente")))
                .andReturn().getResponse().getContentAsString();
        mvc.perform(get("/api/v1/businesses/{id}/products", owner.businessId())
                        .param("sort", "PRICE_HIGH").param("cursor", JsonPath.<String>read(first, "$.nextCursor")).cookie(owner.session()))
                .andExpect(jsonPath("$.items[*].name", contains("Arroz", "Bolsa")))
                .andExpect(jsonPath("$.nextCursor").doesNotExist());

        create(owner, product("Afinado", "UNIT", "NONE", "").replace("\"PRODUCT\"", "\"SERVICE\"").replace(":150}", ":2000}"));

        var lowFirst = mvc.perform(get("/api/v1/businesses/{id}/products", owner.businessId())
                        .param("sort", "STOCK_LOW").param("limit", "4").cookie(owner.session()))
                .andExpect(jsonPath("$.items[*].name", contains("Detergente", "Bolsa", "Cerveza", "Arroz")))
                .andReturn().getResponse().getContentAsString();
        mvc.perform(get("/api/v1/businesses/{id}/products", owner.businessId())
                        .param("sort", "STOCK_LOW").param("cursor", JsonPath.<String>read(lowFirst, "$.nextCursor")).cookie(owner.session()))
                .andExpect(jsonPath("$.items[*].name", contains("Afinado")));
        mvc.perform(get("/api/v1/businesses/{id}/products", owner.businessId()).param("sort", "PRICE_LOW").cookie(owner.session()))
                .andExpect(jsonPath("$.items[0].name").value("Bolsa"));
        mvc.perform(get("/api/v1/businesses/{id}/products", owner.businessId()).param("sort", "STOCK_HIGH").cookie(owner.session()))
                .andExpect(jsonPath("$.items[0].name").value("Arroz"))
                .andExpect(jsonPath("$.items[4].name").value("Afinado"));
    }

    @Test
    void aPageFromOneOrderCannotContinueAnother() throws Exception {
        var owner = registerBusiness();
        for (var name : List.of("Alfa", "Beta", "Gamma")) {
            create(owner, product(name, "UNIT", "NONE", ""));
        }
        var first = mvc.perform(get("/api/v1/businesses/{id}/products", owner.businessId()).param("limit", "2").cookie(owner.session()))
                .andReturn().getResponse().getContentAsString();

        mvc.perform(get("/api/v1/businesses/{id}/products", owner.businessId())
                        .param("sort", "PRICE_HIGH").param("cursor", JsonPath.<String>read(first, "$.nextCursor")).cookie(owner.session()))
                .andExpect(status().isBadRequest());
    }

    @Test
    void aCashierSellsButCannotChangeProductsOrSeeCosts() throws Exception {
        var owner = registerBusiness();
        var productId = create(owner, product("Chocolate", "UNIT", "NONE", ""));
        move(owner, productId, "\"action\":\"OPENING\",\"quantity\":1000,\"totalCostCents\":500").andExpect(status().isCreated());
        var cashier = worker(owner, "CASHIER");

        mvc.perform(get("/api/v1/businesses/{id}/products/{p}", owner.businessId(), productId).cookie(cashier))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.stockValueCents").doesNotExist());
        mvc.perform(get("/api/v1/businesses/{id}/products/{p}/movements", owner.businessId(), productId).cookie(cashier))
                .andExpect(jsonPath("$.items[0].valueCents").doesNotExist());
        update(cashier, owner.businessId(), productId, 1, product("Otro", "UNIT", "NONE", "")).andExpect(status().isForbidden());
        mvc.perform(signed(post("/api/v1/businesses/{id}/stock-movements", owner.businessId()), cashier)
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content(movement(productId, branch(owner), "\"action\":\"LOSS\",\"quantity\":1000")))
                .andExpect(status().isForbidden());
    }

    @Test
    void aWarehouseWorkerCannotChangePricesAndRespectsTheAdjustmentLimit() throws Exception {
        var owner = registerBusiness();
        var productId = create(owner, product("Cemento", "UNIT", "NONE", ""));
        var worker = worker(owner, "WAREHOUSE");
        var presentation = JsonPath.<String>read(detail(owner, productId).andReturn().getResponse().getContentAsString(), "$.presentations[0].id");
        var body = """
                {"kind":"PRODUCT","name":"Cemento","unit":"UNIT","tracking":"NONE","minimumStock":0,"requiresPrescription":false,
                 "presentations":[{"id":"%s","name":"Unidad","factor":1000,"priceCents":%d}]}
                """;

        update(worker, owner.businessId(), productId, 1, body.formatted(presentation, 999)).andExpect(status().isForbidden());
        update(worker, owner.businessId(), productId, 1, body.formatted(presentation, 150)).andExpect(status().isNoContent());
        mvc.perform(signed(post("/api/v1/businesses/{id}/stock-movements", owner.businessId()), worker)
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content(movement(productId, branch(owner), "\"action\":\"OPENING\",\"quantity\":6000000")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("STOCK_LIMIT_EXCEEDED"));
    }

    @Test
    void anotherBusinessCannotReachTheseProducts() throws Exception {
        var owner = registerBusiness();
        var stranger = registerBusiness();
        var productId = create(owner, product("Secreto", "UNIT", "NONE", ""));

        mvc.perform(get("/api/v1/businesses/{id}/products/{p}", owner.businessId(), productId).cookie(stranger.session())).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/businesses/{id}/products/{p}", stranger.businessId(), productId).cookie(stranger.session())).andExpect(status().isNotFound());
    }

    private static String product(String name, String unit, String tracking, String extra) {
        return """
                {"kind":"PRODUCT","name":"%s","unit":"%s","tracking":"%s","requiresPrescription":false%s,
                 "presentations":[{"name":"Unidad","factor":1000,"priceCents":150}]}
                """.formatted(name, unit, tracking, extra);
    }

    private ResultActions send(Owner owner, String body) throws Exception {
        return mvc.perform(signed(post("/api/v1/businesses/{id}/products", owner.businessId()), owner.session())
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .content(body));
    }

    private String create(Owner owner, String body) throws Exception {
        return JsonPath.read(send(owner, body).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
    }

    private ResultActions detail(Owner owner, String productId) throws Exception {
        return mvc.perform(get("/api/v1/businesses/{id}/products/{p}", owner.businessId(), productId).cookie(owner.session()));
    }

    private ResultActions update(Cookie session, UUID businessId, String productId, int version, String product) throws Exception {
        return mvc.perform(signed(put("/api/v1/businesses/{id}/products/{p}", businessId, productId), session)
                .content("{\"version\":%d,\"product\":%s}".formatted(version, product)));
    }

    private String branch(Owner owner) throws Exception {
        var branches = mvc.perform(get("/api/v1/businesses/{id}/branches", owner.businessId()).cookie(owner.session()))
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(branches, "$[0].id");
    }

    private static String movement(String productId, String branchId, String fields) {
        return "{\"productId\":\"%s\",\"branchId\":\"%s\",%s}".formatted(productId, branchId, fields);
    }

    private ResultActions move(Owner owner, String productId, String fields) throws Exception {
        return moveIn(owner, productId, branch(owner), fields);
    }

    private ResultActions moveIn(Owner owner, String productId, String branchId, String fields) throws Exception {
        return mvc.perform(signed(post("/api/v1/businesses/{id}/stock-movements", owner.businessId()), owner.session())
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .content(movement(productId, branchId, fields)));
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
