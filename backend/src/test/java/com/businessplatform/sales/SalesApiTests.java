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
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;

class SalesApiTests extends PlatformIntegrationTest {

    private static final String NEW_PASSWORD = "otra frase larga y segura";
    private static final String CASH = "{\"method\":\"CASH\"}";

    @Autowired
    private TenancyService tenancy;

    /** One product as the sale screen knows it. */
    private record Item(String id, String presentationId, int priceCents) {

        String line(long quantity, String extra) {
            return "{\"productId\":\"%s\",\"presentationId\":\"%s\",\"quantity\":%d,\"seenPriceCents\":%d%s}"
                    .formatted(id, presentationId, quantity, priceCents, extra);
        }

        String line(long quantity) {
            return line(quantity, "");
        }
    }

    @Test
    void oneSaleMixesEveryKindOfProduct() throws Exception {
        var owner = registerBusiness();
        var rice = item(owner, "Arroz", "KILOGRAM", "NONE", "", 400);
        var pills = item(owner, "Paracetamol", "UNIT", "LOT", "", 100);
        var phone = item(owner, "Celular", "UNIT", "SERIAL", ",\"serialKind\":\"GENERIC\"", 50_000);
        var haircut = service(owner, "Corte de cabello", 1_500);
        stock(owner, rice, "\"action\":\"OPENING\",\"quantity\":10000,\"totalCostCents\":2000");
        stock(owner, pills, "\"action\":\"OPENING\",\"quantity\":20000,\"totalCostCents\":1000,\"expiresOn\":\"2099-01-01\"");
        stock(owner, phone, "\"action\":\"OPENING\",\"quantity\":1000,\"totalCostCents\":30000,\"serials\":[\"SERIE-1\"]");

        sell(owner, CASH, rice.line(250), pills.line(3000), phone.line(1000, ",\"serials\":[\"SERIE-1\"]"), haircut.line(1000))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value("CI-00000001"))
                .andExpect(jsonPath("$.lines", hasSize(4)))
                .andExpect(jsonPath("$.lines[0].totalCents").value(100))
                .andExpect(jsonPath("$.lines[2].serials[0]").value("SERIE-1"))
                .andExpect(jsonPath("$.totalCents").value(51_900))
                .andExpect(jsonPath("$.soldByName").value("Ana María Quispe"));

        assertThat(stockOf(owner, rice)).isEqualTo(9_750);
        assertThat(stockOf(owner, pills)).isEqualTo(17_000);
        assertThat(stockOf(owner, phone)).isZero();
        mvc.perform(get("/api/v1/businesses/{id}/products/{p}/movements", owner.businessId(), rice.id()).cookie(owner.session()))
                .andExpect(jsonPath("$.items[0].type").value("SALE"))
                .andExpect(jsonPath("$.items[0].quantity").value(-250))
                .andExpect(jsonPath("$.items[0].valueCents").value(-50));
    }

    @Test
    void presentationsUseTheirOwnPriceAndDrawFromTheSameStock() throws Exception {
        var owner = registerBusiness();
        var created = create(owner, """
                {"kind":"PRODUCT","name":"Aspirina","unit":"UNIT","tracking":"NONE","requiresPrescription":false,
                 "presentations":[{"name":"Pastilla","factor":1000,"priceCents":100},{"name":"Blíster","factor":10000,"priceCents":800}]}
                """);
        var detail = detail(owner, created);
        var blister = new Item(created, JsonPath.read(detail, "$.presentations[1].id"), 800);
        stock(owner, blister, "\"action\":\"OPENING\",\"quantity\":30000");

        sell(owner, CASH, blister.line(2000)).andExpect(jsonPath("$.totalCents").value(1_600));

        assertThat(stockOf(owner, blister)).isEqualTo(10_000);
    }

    @Test
    void theServerDecidesThePrice() throws Exception {
        var owner = registerBusiness();
        var soap = stocked(owner, "Jabón", 500, 5_000);

        sell(owner, CASH, soap.line(1000, ",\"unitPriceCents\":900"))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("INVALID_PRICE"));
        var altered = new Item(soap.id(), soap.presentationId(), 1);
        sell(owner, CASH, altered.line(1000))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PRICE_CHANGED"));

        assertThat(stockOf(owner, soap)).isEqualTo(5_000);
    }

    @Test
    void repeatingASaleAfterALostConnectionDoesNotSellTwice() throws Exception {
        var owner = registerBusiness();
        var water = stocked(owner, "Agua", 200, 5_000);
        var key = UUID.randomUUID().toString();
        var body = sale(branch(owner), CASH, water.line(1000));

        var first = mvc.perform(signed(post("/api/v1/businesses/{id}/sales", owner.businessId()), owner.session()).header("Idempotency-Key", key).content(body))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        var second = mvc.perform(signed(post("/api/v1/businesses/{id}/sales", owner.businessId()), owner.session()).header("Idempotency-Key", key).content(body))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();

        assertThat(JsonPath.<String>read(second, "$.id")).isEqualTo(JsonPath.<String>read(first, "$.id"));
        assertThat(stockOf(owner, water)).isEqualTo(4_000);
    }

    @Test
    void aSaleWithoutARetryKeyIsRejected() throws Exception {
        var owner = registerBusiness();
        var water = stocked(owner, "Agua", 200, 5_000);

        mvc.perform(signed(post("/api/v1/businesses/{id}/sales", owner.businessId()), owner.session()).content(sale(branch(owner), CASH, water.line(1000))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_REQUIRED"));
    }

    @Test
    void simultaneousSalesNeverTakeTheSameLastUnits() throws Exception {
        var owner = registerBusiness();
        var milk = item(owner, "Leche", "UNIT", "LOT", "", 400);
        stock(owner, milk, "\"action\":\"OPENING\",\"quantity\":3000,\"expiresOn\":\"2099-01-01\"");
        var branchId = branch(owner);
        var attempts = new ArrayList<Callable<Integer>>();
        for (var index = 0; index < 8; index++) {
            attempts.add(() -> sellIn(owner, branchId, CASH, milk.line(1000)).andReturn().getResponse().getStatus());
        }

        try (var pool = Executors.newFixedThreadPool(8)) {
            var statuses = new ArrayList<Integer>();
            for (var result : pool.invokeAll(attempts)) {
                statuses.add(result.get());
            }
            assertThat(statuses).filteredOn(code -> code == 201).hasSize(3);
            assertThat(statuses).filteredOn(code -> code == 409).hasSize(5);
        }
        assertThat(stockOf(owner, milk)).isZero();
    }

    @Test
    void receiptNumbersFollowEachOtherWithoutGaps() throws Exception {
        var owner = registerBusiness();
        var salt = stocked(owner, "Sal", 150, 5_000);
        var phone = item(owner, "Radio", "UNIT", "SERIAL", ",\"serialKind\":\"GENERIC\"", 9_000);

        sell(owner, CASH, salt.line(1000)).andExpect(jsonPath("$.code").value("CI-00000001"));
        sell(owner, CASH, phone.line(1000, ",\"serials\":[\"NO-EXISTE\"]")).andExpect(status().isConflict());
        sell(owner, CASH, salt.line(1000)).andExpect(jsonPath("$.code").value("CI-00000002"));
    }

    @Test
    void ifOneLineFailsNothingIsSold() throws Exception {
        var owner = registerBusiness();
        var sugar = stocked(owner, "Azúcar", 400, 5_000);
        var radio = item(owner, "Radio", "UNIT", "SERIAL", ",\"serialKind\":\"GENERIC\"", 9_000);

        sell(owner, CASH, sugar.line(1000), radio.line(1000, ",\"serials\":[\"NO-EXISTE\"]"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SERIAL_NOT_AVAILABLE"));

        assertThat(stockOf(owner, sugar)).isEqualTo(5_000);
        assertThat(count(owner, "sale")).isZero();
    }

    @Test
    void expiredLotsAreNeverSoldAndTheNextToExpireLeavesFirst() throws Exception {
        var owner = registerBusiness();
        var syrup = item(owner, "Jarabe", "UNIT", "LOT", "", 1_200);
        stock(owner, syrup, "\"action\":\"OPENING\",\"quantity\":5000,\"lotCode\":\"VIEJO\",\"expiresOn\":\"2020-01-01\"");
        stock(owner, syrup, "\"action\":\"OPENING\",\"quantity\":2000,\"lotCode\":\"LEJANO\",\"expiresOn\":\"2099-06-01\"");
        stock(owner, syrup, "\"action\":\"OPENING\",\"quantity\":2000,\"lotCode\":\"CERCANO\",\"expiresOn\":\"2098-06-01\"");

        sell(owner, CASH, syrup.line(3000)).andExpect(status().isCreated());

        assertThat(lotQuantity(owner, "VIEJO")).isEqualTo(5_000);
        assertThat(lotQuantity(owner, "CERCANO")).isZero();
        assertThat(lotQuantity(owner, "LEJANO")).isEqualTo(1_000);
        sell(owner, CASH, syrup.line(2000))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PRODUCT_EXPIRED"));
    }

    @Test
    void sellingWithoutStockWarnsAndLeavesAPendingReview() throws Exception {
        var owner = registerBusiness();
        var candy = stocked(owner, "Caramelo", 50, 1_000);

        sell(owner, CASH, candy.line(3000))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.lines[0].shortageQuantity").value(2_000));

        assertThat(stockOf(owner, candy)).isZero();
        assertThat(count(owner, "sale_shortage")).isEqualTo(1);
    }

    @Test
    void theOwnerCanBlockSellingWithoutStock() throws Exception {
        var owner = registerBusiness();
        var candy = stocked(owner, "Caramelo", 50, 1_000);
        mvc.perform(signed(put("/api/v1/businesses/{id}/sale-settings", owner.businessId()), owner.session()).content("{\"allowSaleWithoutStock\":false,\"defaultPaymentMethod\":\"YAPE\"}"))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/businesses/{id}/sale-settings", owner.businessId()).cookie(owner.session()))
                .andExpect(jsonPath("$.allowSaleWithoutStock").value(false))
                .andExpect(jsonPath("$.defaultPaymentMethod").value("YAPE"));
        mvc.perform(signed(put("/api/v1/businesses/{id}/sale-settings", owner.businessId()), worker(owner, "CASHIER"))
                        .content("{\"allowSaleWithoutStock\":true,\"defaultPaymentMethod\":\"CASH\"}"))
                .andExpect(status().isForbidden());

        sell(owner, CASH, candy.line(3000))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INSUFFICIENT_STOCK"));

        assertThat(stockOf(owner, candy)).isEqualTo(1_000);
    }

    @Test
    void lotsAndSerialsAlwaysNeedRealStock() throws Exception {
        var owner = registerBusiness();
        var pills = item(owner, "Ibuprofeno", "UNIT", "LOT", "", 100);
        var phone = item(owner, "Tablet", "UNIT", "SERIAL", ",\"serialKind\":\"GENERIC\"", 9_000);

        sell(owner, CASH, pills.line(1000)).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("INSUFFICIENT_STOCK"));
        sell(owner, CASH, phone.line(1000)).andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.code").value("SERIALS_DO_NOT_MATCH"));
    }

    @Test
    void aRoleCanOnlyDiscountUpToItsLimit() throws Exception {
        var owner = registerBusiness();
        var oil = stocked(owner, "Aceite", 1_000, 9_000);
        var cashier = worker(owner, "CASHIER");

        sellAs(cashier, owner, CASH, oil.line(1000, ",\"unitPriceCents\":950"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.discountCents").value(50))
                .andExpect(jsonPath("$.lines[0].listPriceCents").value(1_000));
        sellAs(cashier, owner, CASH, oil.line(1000, ",\"unitPriceCents\":949"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("DISCOUNT_LIMIT_EXCEEDED"));
    }

    @Test
    void onlyPeopleAllowedToSellCanSell() throws Exception {
        var owner = registerBusiness();
        var oil = stocked(owner, "Aceite", 1_000, 9_000);

        sellAs(worker(owner, "WAREHOUSE"), owner, CASH, oil.line(1000)).andExpect(status().isForbidden());
    }

    @Test
    void cashGivesChangeAndCannotFallShort() throws Exception {
        var owner = registerBusiness();
        var bread = stocked(owner, "Pan", 350, 9_000);

        sell(owner, "{\"method\":\"CASH\",\"tenderedCents\":1000}", bread.line(1000))
                .andExpect(jsonPath("$.payment.changeCents").value(650))
                .andExpect(jsonPath("$.payment.tenderedCents").value(1_000));
        sell(owner, CASH, bread.line(1000)).andExpect(jsonPath("$.payment.tenderedCents").value(350));
        sell(owner, "{\"method\":\"YAPE\"}", bread.line(1000))
                .andExpect(jsonPath("$.payment.method").value("YAPE"))
                .andExpect(jsonPath("$.payment.changeCents").value(0));
        sell(owner, "{\"method\":\"CASH\",\"tenderedCents\":100}", bread.line(1000))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("INSUFFICIENT_CASH"));
    }

    @Test
    void prescriptionsMustBeVerifiedAndArchivedProductsCannotBeSold() throws Exception {
        var owner = registerBusiness();
        var created = create(owner, """
                {"kind":"PRODUCT","name":"Amoxicilina","unit":"UNIT","tracking":"NONE","requiresPrescription":true,
                 "presentations":[{"name":"Cápsula","factor":1000,"priceCents":200}]}
                """);
        var antibiotic = new Item(created, JsonPath.read(detail(owner, created), "$.presentations[0].id"), 200);
        stock(owner, antibiotic, "\"action\":\"OPENING\",\"quantity\":5000");

        sell(owner, CASH, antibiotic.line(1000)).andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.code").value("PRESCRIPTION_REQUIRED"));
        sell(owner, CASH, antibiotic.line(5000, ",\"prescriptionVerified\":true")).andExpect(status().isCreated());

        mvc.perform(signed(post("/api/v1/businesses/{id}/products/{p}/archive", owner.businessId(), created), owner.session())).andExpect(status().isNoContent());
        sell(owner, CASH, antibiotic.line(1000, ",\"prescriptionVerified\":true")).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PRODUCT_ARCHIVED"));
    }

    @Test
    void variantsMustBeChosenWhenThereAreSeveral() throws Exception {
        var owner = registerBusiness();
        var created = create(owner, """
                {"kind":"PRODUCT","name":"Polo","unit":"UNIT","tracking":"NONE","requiresPrescription":false,
                 "variants":[{"name":"Talla S"},{"name":"Talla M"}],
                 "presentations":[{"name":"Unidad","factor":1000,"priceCents":3000}]}
                """);
        var detail = detail(owner, created);
        var shirt = new Item(created, JsonPath.read(detail, "$.presentations[0].id"), 3_000);
        var medium = JsonPath.<String>read(detail, "$.variants[1].id");
        mvc.perform(signed(post("/api/v1/businesses/{id}/stock-movements", owner.businessId()), owner.session())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content("{\"productId\":\"%s\",\"variantId\":\"%s\",\"branchId\":\"%s\",\"action\":\"OPENING\",\"quantity\":2000}".formatted(created, medium, branch(owner))))
                .andExpect(status().isCreated());

        sell(owner, CASH, shirt.line(1000)).andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.code").value("VARIANT_REQUIRED"));
        sell(owner, CASH, shirt.line(1000, ",\"variantId\":\"%s\"".formatted(UUID.randomUUID()))).andExpect(status().isNotFound());
        sell(owner, CASH, shirt.line(1000, ",\"variantId\":\"%s\"".formatted(medium)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.lines[0].variantName").value("Talla M"));
    }

    @Test
    void countedGoodsCannotBeSoldInFractions() throws Exception {
        var owner = registerBusiness();
        var soap = stocked(owner, "Jabón", 500, 5_000);

        sell(owner, CASH, soap.line(500)).andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.code").value("INVALID_QUANTITY"));
    }

    @Test
    void aSaleIsNeverEditedOrDeleted() throws Exception {
        var owner = registerBusiness();
        var soap = stocked(owner, "Jabón", 500, 5_000);
        sell(owner, CASH, soap.line(1000)).andExpect(status().isCreated());
        var jdbc = tenancy.open(owner.businessId()).jdbc();

        for (var table : List.of("sale", "sale_line", "sale_payment")) {
            assertThatThrownBy(() -> jdbc.update("DELETE FROM " + table)).hasMessageContaining("append-only");
            assertThatThrownBy(() -> jdbc.execute("TRUNCATE " + table + " CASCADE")).hasMessageContaining("append-only");
        }
        assertThatThrownBy(() -> jdbc.update("UPDATE sale SET total_cents = 1, subtotal_cents = 1, discount_cents = 0")).hasMessageContaining("append-only");
    }

    @Test
    void aSaleCanBeReadAgainOnlyByThoseAllowed() throws Exception {
        var owner = registerBusiness();
        var stranger = registerBusiness();
        var soap = stocked(owner, "Jabón", 500, 5_000);
        var sold = sell(owner, CASH, soap.line(1000)).andReturn().getResponse().getContentAsString();
        var saleId = JsonPath.<String>read(sold, "$.id");

        mvc.perform(get("/api/v1/businesses/{id}/sales/{s}", owner.businessId(), saleId).cookie(owner.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lines[0].productName").value("Jabón"));
        mvc.perform(get("/api/v1/businesses/{id}/sales/{s}", owner.businessId(), saleId).cookie(worker(owner, "SERVICE_PROFESSIONAL")))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/businesses/{id}/sales/{s}", owner.businessId(), saleId).cookie(stranger.session())).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/businesses/{id}/sales/{s}", stranger.businessId(), saleId).cookie(stranger.session())).andExpect(status().isNotFound());
    }

    @Test
    void eachLineRemembersWhoAttended() throws Exception {
        var owner = registerBusiness();
        var haircut = service(owner, "Corte", 1_500);
        var me = JsonPath.<String>read(mvc.perform(get("/api/v1/me").cookie(owner.session())).andReturn().getResponse().getContentAsString(), "$.person.id");

        sell(owner, CASH, haircut.line(1000, ",\"attendedBy\":\"%s\"".formatted(me)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.lines[0].attendedBy").value(me))
                .andExpect(jsonPath("$.lines[0].attendedByName").value("Ana María Quispe"));
        sell(owner, CASH, haircut.line(1000, ",\"attendedBy\":\"%s\"".formatted(UUID.randomUUID())))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("ATTENDANT_NOT_FOUND"));
    }

    @Test
    void aWalletPaymentNobodySawWaitsForTheOwner() throws Exception {
        var owner = registerBusiness();
        var bread = stocked(owner, "Pan", 350, 9_000);
        var cashier = worker(owner, "CASHIER");

        sell(owner, "{\"method\":\"YAPE\",\"walletConfirmed\":true}", bread.line(1000)).andExpect(jsonPath("$.payment.walletConfirmed").value(true));
        sell(owner, "{\"method\":\"CARD\"}", bread.line(1000)).andExpect(jsonPath("$.payment.walletConfirmed").value(true));
        var waiting = sell(owner, "{\"method\":\"PLIN\"}", bread.line(1000))
                .andExpect(jsonPath("$.payment.walletConfirmed").value(false))
                .andReturn().getResponse().getContentAsString();
        var missing = sell(owner, "{\"method\":\"YAPE\"}", bread.line(1000)).andReturn().getResponse().getContentAsString();
        var saleId = JsonPath.<String>read(waiting, "$.id");
        var missingId = JsonPath.<String>read(missing, "$.id");

        mvc.perform(get("/api/v1/businesses/{id}/branches/{b}/wallet-reviews", owner.businessId(), branch(owner)).cookie(owner.session()))
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].method").value("PLIN"));
        mvc.perform(get("/api/v1/businesses/{id}/branches/{b}/wallet-reviews", owner.businessId(), branch(owner)).cookie(cashier)).andExpect(status().isForbidden());
        review(cashier, owner, saleId, "{\"received\":true}").andExpect(status().isForbidden());

        review(owner.session(), owner, saleId, "{\"received\":true}").andExpect(status().isOk());
        review(owner.session(), owner, saleId, "{\"received\":true}").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("WALLET_NOT_PENDING"));
        review(owner.session(), owner, missingId, "{\"received\":false}").andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.code").value("NOTE_REQUIRED"));
        review(owner.session(), owner, missingId, "{\"received\":false,\"note\":\"No llegó\"}").andExpect(status().isOk());
        review(owner.session(), owner, UUID.randomUUID().toString(), "{\"received\":true}").andExpect(status().isNotFound());

        mvc.perform(get("/api/v1/businesses/{id}/sales/{s}", owner.businessId(), saleId).cookie(owner.session()))
                .andExpect(jsonPath("$.payment.walletConfirmed").value(true));
        mvc.perform(get("/api/v1/businesses/{id}/sales/{s}", owner.businessId(), missingId).cookie(owner.session()))
                .andExpect(jsonPath("$.payment.walletConfirmed").value(false));
        mvc.perform(get("/api/v1/businesses/{id}/branches/{b}/wallet-reviews", owner.businessId(), branch(owner)).cookie(owner.session()))
                .andExpect(jsonPath("$", hasSize(0)));
    }

    private ResultActions review(Cookie session, Owner owner, String saleId, String body) throws Exception {
        return mvc.perform(signed(post("/api/v1/businesses/{id}/sales/{s}/wallet-review", owner.businessId(), saleId), session).content(body));
    }

    private static String misc(String name, long priceCents, long quantity) {
        return "{\"misc\":{\"name\":\"%s\",\"priceCents\":%d},\"quantity\":%d}".formatted(name, priceCents, quantity);
    }

    private void useMiscItems(Owner owner) throws Exception {
        mvc.perform(signed(put("/api/v1/businesses/{id}/capabilities", owner.businessId()), owner.session()).content("{\"enabled\":[\"MISC_ITEMS\"]}"))
                .andExpect(status().isNoContent());
    }

    @Test
    void aMiscItemIsSoldOnlyWhereTheFunctionIsOn() throws Exception {
        var owner = registerBusiness();
        var soap = stocked(owner, "Jabón", 500, 5_000);

        sell(owner, CASH, misc("Pelota chica", 350, 2000))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MISC_ITEMS_NOT_ENABLED"));
        useMiscItems(owner);
        var movements = count(owner, "stock_movement");

        sell(owner, CASH, misc("  Pelota   chica ", 350, 2000), soap.line(1000))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.totalCents").value(1_200))
                .andExpect(jsonPath("$.lines[0].productName").value("Pelota chica"))
                .andExpect(jsonPath("$.lines[0].productId").doesNotExist())
                .andExpect(jsonPath("$.lines[0].unregistered").value(true))
                .andExpect(jsonPath("$.lines[0].totalCents").value(700))
                .andExpect(jsonPath("$.lines[1].unregistered").value(false));

        assertThat(count(owner, "stock_movement")).isEqualTo(movements + 1);
        assertThat(stockOf(owner, soap)).isEqualTo(4_000);
    }

    @Test
    void onlyRolesTheOwnerAllowsSellMiscItems() throws Exception {
        var owner = registerBusiness();
        useMiscItems(owner);

        sellAs(worker(owner, "CASHIER"), owner, CASH, misc("Llavero", 200, 1000))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MISC_ITEM_FORBIDDEN"));
        sellAs(worker(owner, "MANAGER"), owner, CASH, misc("Llavero", 200, 1000)).andExpect(status().isCreated());
    }

    @Test
    void aMiscItemNeedsANamePriceAndWholeUnits() throws Exception {
        var owner = registerBusiness();
        var soap = stocked(owner, "Jabón", 500, 5_000);
        useMiscItems(owner);

        sell(owner, CASH, misc("Llavero", 200, 1500)).andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.code").value("INVALID_QUANTITY"));
        sell(owner, CASH, misc("Llavero", 0, 1000)).andExpect(status().isBadRequest());
        sell(owner, CASH, misc(" ", 200, 1000)).andExpect(status().isBadRequest());
        sell(owner, CASH, "{\"misc\":{\"name\":\"Llavero\",\"priceCents\":200},\"quantity\":1000,\"unitPriceCents\":100}")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("INVALID_PRICE"));
        sell(owner, CASH, "{\"productId\":\"%s\",\"presentationId\":\"%s\",\"misc\":{\"name\":\"Llavero\",\"priceCents\":200},\"quantity\":1000}"
                        .formatted(soap.id(), soap.presentationId()))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("INVALID_LINE"));
        sell(owner, CASH, "{\"quantity\":1000,\"seenPriceCents\":200}")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("INVALID_LINE"));

        assertThat(count(owner, "sale")).isZero();
    }

    @Test
    void aMiscItemCannotSkipAPrescription() throws Exception {
        var owner = registerBusiness();
        useMiscItems(owner);
        item(owner, "Clonazepam 2 mg", "UNIT", "NONE", ",\"controlled\":true", 150);
        item(owner, "Amoxicilina 500 mg", "UNIT", "NONE", ",\"requiresPrescription\":true", 200);

        sell(owner, CASH, misc("CLONAZEPAM", 150, 1000))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("MISC_NEEDS_PRESCRIPTION"));
        sell(owner, CASH, misc("amoxicilína genérica", 200, 1000))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("MISC_NEEDS_PRESCRIPTION"));
        sell(owner, CASH, misc("Pelota chica", 350, 1000)).andExpect(status().isCreated());
    }

    @Test
    void miscItemsWaitToBeRegisteredOrDismissed() throws Exception {
        var owner = registerBusiness();
        var stranger = registerBusiness();
        useMiscItems(owner);
        sell(owner, CASH, misc("Pelota chica", 350, 2000)).andExpect(status().isCreated());
        sell(owner, CASH, misc("Vela aromática", 600, 1000)).andExpect(status().isCreated());
        var cashier = worker(owner, "CASHIER");
        var pending = "/api/v1/businesses/{id}/branches/{b}/unregistered-items";

        var listed = mvc.perform(get(pending, owner.businessId(), branch(owner)).cookie(owner.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].name").value("Vela aromática"))
                .andExpect(jsonPath("$[1].quantity").value(2000))
                .andExpect(jsonPath("$[1].unitPriceCents").value(350))
                .andExpect(jsonPath("$[1].soldByName").value("Ana María Quispe"))
                .andReturn().getResponse().getContentAsString();
        var candle = JsonPath.<String>read(listed, "$[0].lineId");
        var ball = JsonPath.<String>read(listed, "$[1].lineId");
        mvc.perform(get(pending, owner.businessId(), branch(owner)).cookie(cashier)).andExpect(status().isForbidden());
        resolve(cashier, owner, ball, "{}").andExpect(status().isForbidden());
        resolve(stranger.session(), owner, ball, "{}").andExpect(status().isNotFound());
        resolve(owner.session(), owner, ball, "{\"productId\":\"%s\"}".formatted(UUID.randomUUID())).andExpect(status().isNotFound());

        var registered = item(owner, "Pelota chica", "UNIT", "NONE", "", 350);
        resolve(owner.session(), owner, ball, "{\"productId\":\"%s\"}".formatted(registered.id())).andExpect(status().isNoContent());
        resolve(owner.session(), owner, ball, "{}").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("ITEM_ALREADY_RESOLVED"));
        resolve(owner.session(), owner, candle, "{}").andExpect(status().isNoContent());
        resolve(owner.session(), owner, UUID.randomUUID().toString(), "{}").andExpect(status().isNotFound());

        mvc.perform(get(pending, owner.businessId(), branch(owner)).cookie(owner.session())).andExpect(jsonPath("$", hasSize(0)));
        assertThat(stockOf(owner, registered)).isZero();
        var jdbc = tenancy.open(owner.businessId()).jdbc();
        assertThatThrownBy(() -> jdbc.update("UPDATE sale_line SET product_id = ?, variant_id = product_id", UUID.fromString(registered.id())))
                .hasMessageContaining("append-only");
    }

    private ResultActions resolve(Cookie session, Owner owner, String lineId, String body) throws Exception {
        return mvc.perform(signed(post("/api/v1/businesses/{id}/unregistered-items/{l}/resolution", owner.businessId(), lineId), session).content(body));
    }

    @Test
    void aControlledMedicineIsNeverSoldNorSuggested() throws Exception {
        var owner = registerBusiness();
        var clonazepam = item(owner, "Clonazepam", "UNIT", "NONE", ",\"controlled\":true", 150);
        var paracetamol = stocked(owner, "Paracetamol", 100, 5_000);
        stock(owner, clonazepam, "\"action\":\"OPENING\",\"quantity\":5000");
        var calm = stocked(owner, "Valeriana", 900, 5_000);
        mvc.perform(signed(put("/api/v1/businesses/{id}/products/{p}/alternatives", owner.businessId(), paracetamol.id()), owner.session())
                        .content("{\"productIds\":[\"%s\"]}".formatted(clonazepam.id())))
                .andExpect(status().isUnprocessableContent());
        tenancy.open(owner.businessId()).jdbc().update(
                "INSERT INTO product_alternative (product_id, alternative_id, position) VALUES (?, ?, 0)",
                UUID.fromString(paracetamol.id()), UUID.fromString(clonazepam.id()));
        mvc.perform(signed(put("/api/v1/businesses/{id}/products/{p}/alternatives", owner.businessId(), clonazepam.id()), owner.session())
                        .content("{\"productIds\":[\"%s\"]}".formatted(calm.id())))
                .andExpect(status().is2xxSuccessful());

        mvc.perform(get("/api/v1/businesses/{id}/products/{p}", owner.businessId(), clonazepam.id()).cookie(owner.session()))
                .andExpect(jsonPath("$.controlled").value(true))
                .andExpect(jsonPath("$.requiresPrescription").value(true));
        sell(owner, CASH, clonazepam.line(1000, ",\"prescriptionVerified\":true"))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("CONTROLLED_SALE_BLOCKED"));
        mvc.perform(get("/api/v1/businesses/{id}/branches/{b}/sale-catalog", owner.businessId(), branch(owner)).param("search", "clonazepam").cookie(owner.session()))
                .andExpect(jsonPath("$.items[0].availability").value("BLOCKED"))
                .andExpect(jsonPath("$.items[0].alternatives[0].name").value("Valeriana"));
        sell(owner, CASH, paracetamol.line(5000)).andExpect(status().isCreated());
        mvc.perform(get("/api/v1/businesses/{id}/branches/{b}/sale-catalog", owner.businessId(), branch(owner)).param("search", "paracetamol").cookie(owner.session()))
                .andExpect(jsonPath("$.items[0].availability").value("OUT_OF_STOCK"))
                .andExpect(jsonPath("$.items[0].alternatives", hasSize(0)));
        assertThat(stockOf(owner, clonazepam)).isEqualTo(5_000);
    }

    @Test
    void theDayShowsEverySaleWithItsTotals() throws Exception {
        var owner = registerBusiness();
        var stranger = registerBusiness();
        useMiscItems(owner);
        var bread = item(owner, "Pan", "UNIT", "NONE", "", 300);
        stock(owner, bread, "\"action\":\"OPENING\",\"quantity\":10000,\"totalCostCents\":1000");
        var rice = stocked(owner, "Arroz", 1_200, 10_000);
        sell(owner, CASH, bread.line(1000)).andExpect(status().isCreated());
        sell(owner, "{\"method\":\"YAPE\"}", rice.line(1000)).andExpect(status().isCreated());
        sell(owner, CASH, misc("Vela", 400, 1000)).andExpect(status().isCreated());
        var day = "/api/v1/businesses/{id}/branches/{b}/sales";

        mvc.perform(get(day, owner.businessId(), branch(owner)).cookie(owner.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.onlyMine").value(false))
                .andExpect(jsonPath("$.sales", hasSize(3)))
                .andExpect(jsonPath("$.sales[0].code").value("CI-00000003"))
                .andExpect(jsonPath("$.sales[0].firstProductName").value("Vela"))
                .andExpect(jsonPath("$.sales[1].method").value("YAPE"))
                .andExpect(jsonPath("$.sales[1].walletConfirmed").value(false))
                .andExpect(jsonPath("$.summary.count").value(3))
                .andExpect(jsonPath("$.summary.totalCents").value(1_900))
                .andExpect(jsonPath("$.summary.smallSalesCount").value(2))
                .andExpect(jsonPath("$.summary.smallSalesCents").value(700))
                .andExpect(jsonPath("$.summary.miscCents").value(400))
                .andExpect(jsonPath("$.summary.grossProfitCents").value(1_400))
                .andExpect(jsonPath("$.summary.byMethod[?(@.method=='CASH')].amountCents").value(700));
        mvc.perform(get(day, owner.businessId(), branch(owner)).param("day", "2020-01-01").cookie(owner.session()))
                .andExpect(jsonPath("$.sales", hasSize(0)))
                .andExpect(jsonPath("$.summary.totalCents").value(0));
        mvc.perform(get(day, owner.businessId(), branch(owner)).cookie(worker(owner, "CASHIER")))
                .andExpect(jsonPath("$.sales", hasSize(3)))
                .andExpect(jsonPath("$.summary").doesNotExist());
        mvc.perform(get(day, owner.businessId(), branch(owner)).cookie(worker(owner, "SERVICE_PROFESSIONAL")))
                .andExpect(jsonPath("$.onlyMine").value(true))
                .andExpect(jsonPath("$.sales", hasSize(0)));
        mvc.perform(get(day, owner.businessId(), branch(owner)).cookie(worker(owner, "WAREHOUSE")))
                .andExpect(jsonPath("$.onlyMine").value(false))
                .andExpect(jsonPath("$.summary.totalCents").value(1_900));
        mvc.perform(get(day, owner.businessId(), branch(owner)).cookie(worker(owner, "ACCOUNTANT")))
                .andExpect(jsonPath("$.summary.grossProfitCents").value(1_400));
        mvc.perform(get(day, owner.businessId(), branch(owner)).cookie(stranger.session())).andExpect(status().isNotFound());
    }

    @Test
    void whatWasSoldWithoutStockIsReviewedOnce() throws Exception {
        var owner = registerBusiness();
        var candy = stocked(owner, "Caramelo", 50, 1_000);
        sell(owner, CASH, candy.line(3000)).andExpect(status().isCreated());
        var pending = "/api/v1/businesses/{id}/branches/{b}/sale-shortages";

        var listed = mvc.perform(get(pending, owner.businessId(), branch(owner)).cookie(owner.session()))
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].productName").value("Caramelo"))
                .andExpect(jsonPath("$[0].quantity").value(2_000))
                .andExpect(jsonPath("$[0].unit").value("UNIT"))
                .andExpect(jsonPath("$[0].saleCode").value("CI-00000001"))
                .andReturn().getResponse().getContentAsString();
        var shortageId = JsonPath.<String>read(listed, "$[0].id");
        var resolve = "/api/v1/businesses/{id}/sale-shortages/{s}/resolution";

        mvc.perform(get(pending, owner.businessId(), branch(owner)).cookie(worker(owner, "CASHIER"))).andExpect(status().isForbidden());
        mvc.perform(signed(post(resolve, owner.businessId(), shortageId), worker(owner, "CASHIER"))).andExpect(status().isForbidden());
        mvc.perform(signed(post(resolve, owner.businessId(), shortageId), owner.session())).andExpect(status().isNoContent());
        mvc.perform(signed(post(resolve, owner.businessId(), shortageId), owner.session()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SHORTAGE_ALREADY_REVIEWED"));
        mvc.perform(signed(post(resolve, owner.businessId(), UUID.randomUUID()), owner.session())).andExpect(status().isNotFound());
        mvc.perform(get(pending, owner.businessId(), branch(owner)).cookie(owner.session())).andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void aSaleInAnUnknownBranchIsRejected() throws Exception {
        var owner = registerBusiness();
        var haircut = service(owner, "Corte", 1_500);

        sellIn(owner, UUID.randomUUID().toString(), CASH, haircut.line(1000)).andExpect(status().isNotFound());
    }

    private Item item(Owner owner, String name, String unit, String tracking, String extra, int priceCents) throws Exception {
        var id = create(owner, """
                {"kind":"PRODUCT","name":"%s","unit":"%s","tracking":"%s","requiresPrescription":false%s,
                 "presentations":[{"name":"Unidad","factor":1000,"priceCents":%d}]}
                """.formatted(name, unit, tracking, extra, priceCents));
        return new Item(id, JsonPath.read(detail(owner, id), "$.presentations[0].id"), priceCents);
    }

    private Item service(Owner owner, String name, int priceCents) throws Exception {
        var id = create(owner, """
                {"kind":"SERVICE","name":"%s","unit":"UNIT","tracking":"NONE","requiresPrescription":false,
                 "presentations":[{"name":"Servicio","factor":1000,"priceCents":%d}]}
                """.formatted(name, priceCents));
        return new Item(id, JsonPath.read(detail(owner, id), "$.presentations[0].id"), priceCents);
    }

    private Item stocked(Owner owner, String name, int priceCents, long quantity) throws Exception {
        var product = item(owner, name, "UNIT", "NONE", "", priceCents);
        stock(owner, product, "\"action\":\"OPENING\",\"quantity\":%d".formatted(quantity));
        return product;
    }

    private String create(Owner owner, String body) throws Exception {
        var created = mvc.perform(signed(post("/api/v1/businesses/{id}/products", owner.businessId()), owner.session())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content(body))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(created, "$.id");
    }

    private String detail(Owner owner, String productId) throws Exception {
        return mvc.perform(get("/api/v1/businesses/{id}/products/{p}", owner.businessId(), productId).cookie(owner.session()))
                .andReturn().getResponse().getContentAsString();
    }

    private void stock(Owner owner, Item product, String fields) throws Exception {
        mvc.perform(signed(post("/api/v1/businesses/{id}/stock-movements", owner.businessId()), owner.session())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content("{\"productId\":\"%s\",\"branchId\":\"%s\",%s}".formatted(product.id(), branch(owner), fields)))
                .andExpect(status().isCreated());
    }

    private long stockOf(Owner owner, Item product) throws Exception {
        return JsonPath.<Number>read(detail(owner, product.id()), "$.stock").longValue();
    }

    private long lotQuantity(Owner owner, String code) {
        var quantity = tenancy.open(owner.businessId()).jdbc().queryForObject(
                "SELECT b.quantity FROM stock_balance b JOIN stock_lot l ON l.id = b.lot_id WHERE l.code = ?", Long.class, code);
        return quantity == null ? 0 : quantity;
    }

    private long count(Owner owner, String table) {
        var total = tenancy.open(owner.businessId()).jdbc().queryForObject("SELECT count(*) FROM " + table, Long.class);
        return total == null ? 0 : total;
    }

    private String branch(Owner owner) throws Exception {
        var branches = mvc.perform(get("/api/v1/businesses/{id}/branches", owner.businessId()).cookie(owner.session()))
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(branches, "$[0].id");
    }

    private static String sale(String branchId, String payment, String... lines) {
        return "{\"branchId\":\"%s\",\"payment\":%s,\"lines\":[%s]}".formatted(branchId, payment, String.join(",", lines));
    }

    private ResultActions sell(Owner owner, String payment, String... lines) throws Exception {
        return sellIn(owner, branch(owner), payment, lines);
    }

    private ResultActions sellIn(Owner owner, String branchId, String payment, String... lines) throws Exception {
        return mvc.perform(signed(post("/api/v1/businesses/{id}/sales", owner.businessId()), owner.session())
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .content(sale(branchId, payment, lines)));
    }

    private ResultActions sellAs(Cookie session, Owner owner, String payment, String... lines) throws Exception {
        return mvc.perform(signed(post("/api/v1/businesses/{id}/sales", owner.businessId()), session)
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .content(sale(branch(owner), payment, lines)));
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
