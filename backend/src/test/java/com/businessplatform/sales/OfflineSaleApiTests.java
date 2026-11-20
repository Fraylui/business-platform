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
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;

/** A counter that lost its connection keeps selling; each sale reaches the server later, once, as it happened. */
class OfflineSaleApiTests extends PlatformIntegrationTest {

    private static final String CASH = "{\"method\":\"CASH\"}";

    @Autowired
    private TenancyService tenancy;

    private record Item(String id, String presentationId, int priceCents) {

        String line(long quantity, int seenPriceCents) {
            return "{\"productId\":\"%s\",\"presentationId\":\"%s\",\"quantity\":%d,\"seenPriceCents\":%d}".formatted(id, presentationId, quantity, seenPriceCents);
        }

        String line(long quantity) {
            return line(quantity, priceCents);
        }
    }

    @Test
    void aSaleMadeWithoutInternetKeepsItsTimeAndArrivesOnce() throws Exception {
        var owner = registerBusiness();
        var rice = stocked(owner, "Arroz", 450, 10_000);
        var soldAt = Instant.now().minus(2, ChronoUnit.HOURS).truncatedTo(ChronoUnit.SECONDS);
        var key = UUID.randomUUID().toString();
        var body = offlineSale(owner, CASH, "SN-4F2A-0001", soldAt, rice.line(2000));

        var first = send(owner, key, body).andExpect(status().isCreated())
                .andExpect(jsonPath("$.offlineRef").value("SN-4F2A-0001"))
                .andExpect(jsonPath("$.priceChanged").value(false))
                .andReturn().getResponse().getContentAsString();
        var again = send(owner, key, body).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();

        assertThat(JsonPath.<String>read(again, "$.id")).isEqualTo(JsonPath.<String>read(first, "$.id"));
        assertThat(Instant.parse(JsonPath.read(first, "$.soldAt"))).isEqualTo(soldAt);
        assertThat(stockOf(owner, rice)).isEqualTo(8_000);
    }

    @Test
    void aDeviceAheadOfTimeNeverRecordsASaleInTheFuture() throws Exception {
        var owner = registerBusiness();
        var rice = stocked(owner, "Arroz", 450, 10_000);
        var created = send(owner, UUID.randomUUID().toString(), offlineSale(owner, CASH, "SN-4F2A-0002", Instant.now().plus(3, ChronoUnit.HOURS), rice.line(1000)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();

        assertThat(Instant.parse(JsonPath.read(created, "$.soldAt"))).isBeforeOrEqualTo(Instant.now());
    }

    @Test
    void thePriceTheCashierSawIsKeptOnlyIfTheProductReallyHadIt() throws Exception {
        var owner = registerBusiness();
        var milk = stocked(owner, "Leche", 450, 10_000);
        changePrice(owner, milk, 450, 500);

        send(owner, UUID.randomUUID().toString(), offlineSale(owner, CASH, "SN-4F2A-0003", Instant.now().minus(1, ChronoUnit.HOURS), milk.line(1000, 450)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.totalCents").value(450))
                .andExpect(jsonPath("$.priceChanged").value(true));
        send(owner, UUID.randomUUID().toString(), offlineSale(owner, CASH, "SN-4F2A-0004", Instant.now().minus(1, ChronoUnit.HOURS), milk.line(1000, 100)))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("PRICE_UNKNOWN"));
        sell(owner, CASH, milk.line(1000, 450))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PRICE_CHANGED"));
    }

    @Test
    void goodsAlreadyGoneAreRecordedEvenWhenStockFallsShort() throws Exception {
        var owner = registerBusiness();
        var candy = stocked(owner, "Caramelo", 50, 1_000);
        mvc.perform(signed(put("/api/v1/businesses/{id}/sale-settings", owner.businessId()), owner.session())
                        .content("{\"allowSaleWithoutStock\":false,\"defaultPaymentMethod\":\"CASH\"}"))
                .andExpect(status().isNoContent());

        send(owner, UUID.randomUUID().toString(), offlineSale(owner, CASH, "SN-4F2A-0005", Instant.now().minus(5, ChronoUnit.MINUTES), candy.line(3000)))
                .andExpect(status().isCreated());

        assertThat(stockOf(owner, candy)).isEqualTo(0);
    }

    @Test
    void creditNeedsAConnectionAndTheOwnerCanTurnOfflineSellingOff() throws Exception {
        var owner = registerBusiness();
        var rice = stocked(owner, "Arroz", 450, 10_000);
        var lent = offlineSale(owner, CASH, "SN-4F2A-0006", Instant.now(), rice.line(1000))
                .replace("\"lines\"", "\"credit\":{\"customerId\":\"%s\",\"amountCents\":450},\"lines\"".formatted(UUID.randomUUID()));
        send(owner, UUID.randomUUID().toString(), lent)
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("CREDIT_NEEDS_CONNECTION"));

        mvc.perform(signed(put("/api/v1/businesses/{id}/sale-settings", owner.businessId()), owner.session())
                        .content("{\"allowSaleWithoutStock\":true,\"defaultPaymentMethod\":\"CASH\",\"allowOfflineSale\":false}"))
                .andExpect(status().isNoContent());
        mvc.perform(signed(put("/api/v1/businesses/{id}/sale-settings", owner.businessId()), owner.session())
                        .content("{\"allowSaleWithoutStock\":true,\"defaultPaymentMethod\":\"YAPE\"}"))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/businesses/{id}/sale-settings", owner.businessId()).cookie(owner.session()))
                .andExpect(jsonPath("$.allowOfflineSale").value(false));
        send(owner, UUID.randomUUID().toString(), offlineSale(owner, CASH, "SN-4F2A-0007", Instant.now(), rice.line(1000)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("OFFLINE_SALE_OFF"));
    }

    @Test
    void aWalletPaymentNobodyCouldCheckWaitsToBeConfirmed() throws Exception {
        var owner = registerBusiness();
        var rice = stocked(owner, "Arroz", 450, 10_000);
        send(owner, UUID.randomUUID().toString(), offlineSale(owner, "{\"method\":\"YAPE\",\"walletConfirmed\":true}", "SN-4F2A-0008", Instant.now(), rice.line(1000)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.payment.walletConfirmed").value(false));
    }

    @Test
    void withNoRegisterOpenTheMoneyWaitsToBeSettled() throws Exception {
        var owner = registerBusiness();
        var rice = stocked(owner, "Arroz", 450, 10_000);
        mvc.perform(signed(put("/api/v1/businesses/{id}/branches/{b}/cash-mode", owner.businessId(), branch(owner)), owner.session()).content("{\"mode\":\"SHARED\"}"))
                .andExpect(status().isNoContent());

        sell(owner, CASH, rice.line(1000))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CASH_SESSION_REQUIRED"));
        send(owner, UUID.randomUUID().toString(), offlineSale(owner, CASH, "SN-4F2A-0009", Instant.now().minus(30, ChronoUnit.MINUTES), rice.line(1000)))
                .andExpect(status().isCreated());

        var withoutRegister = tenancy.open(owner.businessId()).jdbc().queryForObject(
                "SELECT count(*) FROM cash_movement WHERE type = 'SALE' AND session_id IS NULL", Long.class);
        assertThat(withoutRegister).isEqualTo(1L);
    }

    @Test
    void aDeviceKeepsTheWholeCatalogOfItsBranch() throws Exception {
        var owner = registerBusiness();
        for (var index = 0; index < 35; index += 1) {
            stocked(owner, "Producto %02d".formatted(index), 100 + index, 1_000);
        }

        mvc.perform(get("/api/v1/businesses/{id}/branches/{b}/sale-catalog/snapshot", owner.businessId(), branch(owner)).cookie(owner.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(35))
                .andExpect(jsonPath("$[0].presentations[0].priceCents").value(100));
        mvc.perform(get("/api/v1/businesses/{id}/branches/{b}/sale-catalog/snapshot", owner.businessId(), UUID.randomUUID()).cookie(owner.session()))
                .andExpect(status().isNotFound());
    }

    @Test
    void aSaleRecordedBeforeTheAnswerWasLostIsNotRecordedAgain() throws Exception {
        var owner = registerBusiness();
        var rice = stocked(owner, "Arroz", 450, 10_000);
        var key = UUID.randomUUID().toString();
        var online = sellWithKey(owner, key, CASH, rice.line(1000)).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();

        var kept = send(owner, key, offlineSale(owner, CASH, "SN-4F2A7Q9Z-0010", Instant.now(), rice.line(1000)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();

        assertThat(JsonPath.<String>read(kept, "$.id")).isEqualTo(JsonPath.<String>read(online, "$.id"));
        assertThat(stockOf(owner, rice)).isEqualTo(9_000);
    }

    @Test
    void aTicketReferenceThatAlreadyArrivedReturnsItsSale() throws Exception {
        var owner = registerBusiness();
        var rice = stocked(owner, "Arroz", 450, 10_000);
        var body = offlineSale(owner, CASH, "SN-4F2A7Q9Z-0011", Instant.now(), rice.line(1000));
        var first = send(owner, UUID.randomUUID().toString(), body).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();

        var again = send(owner, UUID.randomUUID().toString(), body).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();

        assertThat(JsonPath.<String>read(again, "$.id")).isEqualTo(JsonPath.<String>read(first, "$.id"));
        assertThat(stockOf(owner, rice)).isEqualTo(9_000);
    }

    @Test
    void aSaleKeptMoreThanAWeekIsRecordedByHand() throws Exception {
        var owner = registerBusiness();
        var rice = stocked(owner, "Arroz", 450, 10_000);
        send(owner, UUID.randomUUID().toString(), offlineSale(owner, CASH, "SN-4F2A7Q9Z-0012", Instant.now().minus(8, ChronoUnit.DAYS), rice.line(1000)))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("OFFLINE_SALE_TOO_OLD"));
    }

    @Test
    void moneyFromAnEarlierDayWaitsToBeSettledInsteadOfEnteringTodaysRegister() throws Exception {
        var owner = registerBusiness();
        var rice = stocked(owner, "Arroz", 450, 10_000);
        mvc.perform(signed(put("/api/v1/businesses/{id}/branches/{b}/cash-mode", owner.businessId(), branch(owner)), owner.session()).content("{\"mode\":\"SHARED\"}"))
                .andExpect(status().isNoContent());
        mvc.perform(signed(post("/api/v1/businesses/{id}/branches/{b}/cash-sessions", owner.businessId(), branch(owner)), owner.session())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content("{\"openingCents\":0}"))
                .andExpect(status().isCreated());

        send(owner, UUID.randomUUID().toString(), offlineSale(owner, CASH, "SN-4F2A7Q9Z-0013", Instant.now().minus(2, ChronoUnit.DAYS), rice.line(1000)))
                .andExpect(status().isCreated());
        send(owner, UUID.randomUUID().toString(), offlineSale(owner, CASH, "SN-4F2A7Q9Z-0014", Instant.now().minus(1, ChronoUnit.MINUTES), rice.line(1000)))
                .andExpect(status().isCreated());

        var jdbc = tenancy.open(owner.businessId()).jdbc();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM cash_movement WHERE type = 'SALE' AND session_id IS NULL AND business_day < current_date - 1", Long.class))
                .isEqualTo(1L);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM cash_movement WHERE type = 'SALE' AND session_id IS NOT NULL", Long.class)).isEqualTo(1L);
    }

    @Test
    void aTicketReferenceMustLookLikeOne() throws Exception {
        var owner = registerBusiness();
        var rice = stocked(owner, "Arroz", 450, 10_000);
        send(owner, UUID.randomUUID().toString(), offlineSale(owner, CASH, "sn 1", Instant.now(), rice.line(1000)))
                .andExpect(status().isBadRequest());
    }

    private String offlineSale(Owner owner, String payment, String ref, Instant soldAt, String... lines) throws Exception {
        return "{\"branchId\":\"%s\",\"payment\":%s,\"offline\":{\"ref\":\"%s\",\"soldAt\":\"%s\"},\"lines\":[%s]}"
                .formatted(branch(owner), payment, ref, soldAt, String.join(",", lines));
    }

    private ResultActions send(Owner owner, String key, String body) throws Exception {
        return mvc.perform(signed(post("/api/v1/businesses/{id}/sales", owner.businessId()), owner.session())
                .header("Idempotency-Key", key)
                .content(body));
    }

    private ResultActions sell(Owner owner, String payment, String... lines) throws Exception {
        return sellWithKey(owner, UUID.randomUUID().toString(), payment, lines);
    }

    private ResultActions sellWithKey(Owner owner, String key, String payment, String... lines) throws Exception {
        return send(owner, key, "{\"branchId\":\"%s\",\"payment\":%s,\"lines\":[%s]}".formatted(branch(owner), payment, String.join(",", lines)));
    }

    /** As if the owner changed the price after the device saved its catalog. */
    private void changePrice(Owner owner, Item product, int from, int to) {
        var jdbc = tenancy.open(owner.businessId()).jdbc();
        jdbc.update("UPDATE product_presentation SET price_cents = ? WHERE id = ?::uuid", to, product.presentationId());
        jdbc.update(
                "INSERT INTO product_price_change (product_id, presentation_name, old_price_cents, new_price_cents, actor_id) VALUES (?::uuid, 'Unidad', ?, ?, ?)",
                product.id(), from, to, UUID.randomUUID());
    }

    private Item stocked(Owner owner, String name, int priceCents, long quantity) throws Exception {
        var created = mvc.perform(signed(post("/api/v1/businesses/{id}/products", owner.businessId()), owner.session())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content("""
                                {"kind":"PRODUCT","name":"%s","unit":"UNIT","tracking":"NONE","requiresPrescription":false,
                                 "presentations":[{"name":"Unidad","factor":1000,"priceCents":%d}]}
                                """.formatted(name, priceCents)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        var id = JsonPath.<String>read(created, "$.id");
        var item = new Item(id, JsonPath.read(detail(owner, id), "$.presentations[0].id"), priceCents);
        mvc.perform(signed(post("/api/v1/businesses/{id}/stock-movements", owner.businessId()), owner.session())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content("{\"productId\":\"%s\",\"branchId\":\"%s\",\"action\":\"OPENING\",\"quantity\":%d}".formatted(id, branch(owner), quantity)))
                .andExpect(status().isCreated());
        return item;
    }

    private String detail(Owner owner, String productId) throws Exception {
        return mvc.perform(get("/api/v1/businesses/{id}/products/{p}", owner.businessId(), productId).cookie(owner.session()))
                .andReturn().getResponse().getContentAsString();
    }

    private long stockOf(Owner owner, Item product) throws Exception {
        return JsonPath.<Number>read(detail(owner, product.id()), "$.stock").longValue();
    }

    private String branch(Owner owner) throws Exception {
        var branches = mvc.perform(get("/api/v1/businesses/{id}/branches", owner.businessId()).cookie(owner.session()))
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(branches, "$[0].id");
    }
}
