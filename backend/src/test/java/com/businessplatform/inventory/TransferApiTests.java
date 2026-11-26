package com.businessplatform.inventory;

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
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;

/** Goods leave a branch, travel and arrive at another with their cost, lots and serials. */
class TransferApiTests extends PlatformIntegrationTest {

    @Autowired
    TenancyService tenancy;

    private record Shop(Owner owner, String centro, String mercado) {}

    private record Item(String id, String presentationId) {

        String line(long units) {
            return "{\"productId\":\"%s\",\"presentationId\":\"%s\",\"quantity\":%d}".formatted(id, presentationId, units * 1000);
        }

        String line(String serial) {
            return "{\"productId\":\"%s\",\"presentationId\":\"%s\",\"quantity\":1000,\"serials\":[\"%s\"]}".formatted(id, presentationId, serial);
        }
    }

    @Test
    void sendTakesStockFromOrigin() throws Exception {
        var shop = shop();
        var nails = stocked(shop, "Clavos", "NONE", "{\"quantity\":10000,\"totalCostCents\":3000}");

        send(shop, nails.line(4))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value("T-000001"))
                .andExpect(jsonPath("$.status").value("IN_TRANSIT"))
                .andExpect(jsonPath("$.fromBranchName").value("Principal"))
                .andExpect(jsonPath("$.toBranchName").value("Mercado"))
                .andExpect(jsonPath("$.valueCents").value(1200))
                .andExpect(jsonPath("$.lines[0].quantity").value(4000))
                .andExpect(jsonPath("$.lines[0].receivedQuantity").doesNotExist());
        stock(shop, nails).andExpect(jsonPath("$.stock").value(6000));
    }

    @Test
    void sentStockCannotBeSoldAtOrigin() throws Exception {
        var shop = shop();
        var nails = stocked(shop, "Clavos", "NONE", "{\"quantity\":5000}");
        mvc.perform(signed(put("/api/v1/businesses/{b}/sale-settings", shop.owner().businessId()), shop.owner().session())
                        .content("{\"allowSaleWithoutStock\":false,\"defaultPaymentMethod\":\"CASH\"}"))
                .andExpect(status().isNoContent());
        send(shop, nails.line(5)).andExpect(status().isCreated());

        mvc.perform(signed(post("/api/v1/businesses/{id}/sales", shop.owner().businessId()), shop.owner().session())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content("{\"branchId\":\"%s\",\"payment\":{\"method\":\"CASH\"},\"lines\":[{\"productId\":\"%s\",\"presentationId\":\"%s\",\"quantity\":1000,\"seenPriceCents\":500}]}"
                                .formatted(shop.centro(), nails.id(), nails.presentationId())))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INSUFFICIENT_STOCK"));
    }

    @Test
    void cannotSendMoreThanStock() throws Exception {
        var shop = shop();
        var nails = stocked(shop, "Clavos", "NONE", "{\"quantity\":10000}");

        send(shop, nails.line(11))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INSUFFICIENT_STOCK"));
        stock(shop, nails).andExpect(jsonPath("$.stock").value(10000));
    }

    @Test
    void servicesCannotBeSent() throws Exception {
        var shop = shop();
        var created = mvc.perform(signed(post("/api/v1/businesses/{id}/products", shop.owner().businessId()), shop.owner().session())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content("""
                                {"kind":"SERVICE","name":"Corte","unit":"UNIT","tracking":"NONE","requiresPrescription":false,
                                 "presentations":[{"name":"Servicio","factor":1000,"priceCents":1500}]}
                                """))
                .andReturn().getResponse().getContentAsString();
        var service = item(shop, JsonPath.read(created, "$.id"));

        send(shop, service.line(1))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("TRANSFER_SERVICE"));
    }

    @Test
    void expiredLotIsNotSent() throws Exception {
        var shop = shop();
        var syrup = stocked(shop, "Jarabe", "LOT", "{\"quantity\":5000,\"lotCode\":\"L1\",\"expiresOn\":\"2020-01-01\"}");

        send(shop, syrup.line(1))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PRODUCT_EXPIRED"));
    }

    @Test
    void sameBranchIsRejected() throws Exception {
        var shop = shop();
        var nails = stocked(shop, "Clavos", "NONE", "{\"quantity\":10000}");

        sendAs(shop, shop.owner().session(), shop.centro(), shop.centro(), false, UUID.randomUUID().toString(), nails.line(1))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("TRANSFER_SAME_BRANCH"));
    }

    @Test
    void cashierWithoutPermissionGets403() throws Exception {
        var shop = shop();
        var nails = stocked(shop, "Clavos", "NONE", "{\"quantity\":10000}");
        var cashier = worker(shop.owner(), "CASHIER");

        sendAs(shop, cashier, shop.centro(), shop.mercado(), false, UUID.randomUUID().toString(), nails.line(1)).andExpect(status().isForbidden());
    }

    @Test
    void cancelReturnsStockWithLots() throws Exception {
        var shop = shop();
        var syrup = stocked(shop, "Jarabe", "LOT", "{\"quantity\":5000,\"lotCode\":\"L1\",\"expiresOn\":\"2099-01-01\",\"totalCostCents\":5000}");
        var transfer = id(send(shop, syrup.line(3)));
        stock(shop, syrup).andExpect(jsonPath("$.lots[0].quantity").value(2000));

        mvc.perform(signed(post("/api/v1/businesses/{b}/transfers/{t}/cancel", shop.owner().businessId(), transfer), shop.owner().session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
        stock(shop, syrup)
                .andExpect(jsonPath("$.stock").value(5000))
                .andExpect(jsonPath("$.lots[0].code").value("L1"))
                .andExpect(jsonPath("$.lots[0].quantity").value(5000))
                .andExpect(jsonPath("$.stockValueCents").value(5000));
        mvc.perform(signed(post("/api/v1/businesses/{b}/transfers/{t}/cancel", shop.owner().businessId(), transfer), shop.owner().session()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TRANSFER_CLOSED"));
    }

    @Test
    void cancelReturnsTheSerial() throws Exception {
        var shop = shop();
        var phone = stocked(shop, "Celular", "SERIAL", "{\"quantity\":1000,\"serials\":[\"SERIE-1\"]}");
        var transfer = id(send(shop, phone.line("SERIE-1")));
        stock(shop, phone).andExpect(jsonPath("$.serials.length()").value(0));

        mvc.perform(signed(post("/api/v1/businesses/{b}/transfers/{t}/cancel", shop.owner().businessId(), transfer), shop.owner().session()))
                .andExpect(status().isOk());
        stock(shop, phone).andExpect(jsonPath("$.serials[0].serial").value("SERIE-1"));
    }

    @Test
    void retryWithSameKeyDoesNotSendTwice() throws Exception {
        var shop = shop();
        var nails = stocked(shop, "Clavos", "NONE", "{\"quantity\":10000}");
        var key = UUID.randomUUID().toString();

        sendAs(shop, shop.owner().session(), shop.centro(), shop.mercado(), false, key, nails.line(4)).andExpect(status().isCreated());
        sendAs(shop, shop.owner().session(), shop.centro(), shop.mercado(), false, key, nails.line(4))
                .andExpect(jsonPath("$.code").value("T-000001"));
        stock(shop, nails).andExpect(jsonPath("$.stock").value(6000));
    }

    @Test
    void destinationStockRisesOnlyWhenReceived() throws Exception {
        var shop = shop();
        var nails = stocked(shop, "Clavos", "NONE", "{\"quantity\":10000,\"totalCostCents\":3000}");
        var sent = send(shop, nails.line(4)).andReturn().getResponse().getContentAsString();
        assertStock(shop, shop.mercado(), nails, 0);

        receive(shop, shop.owner().session(), JsonPath.read(sent, "$.id"), "{\"lineId\":\"%s\",\"quantity\":4000}".formatted(JsonPath.<String>read(sent, "$.lines[0].id")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RECEIVED"))
                .andExpect(jsonPath("$.lines[0].receivedQuantity").value(4000));
        assertStock(shop, shop.mercado(), nails, 4000);
        assertStock(shop, shop.centro(), nails, 6000);
    }

    @Test
    void transferKeepsTotalValue() throws Exception {
        var shop = shop();
        var nails = stocked(shop, "Clavos", "NONE", "{\"quantity\":3000,\"totalCostCents\":1000}");
        var sent = send(shop, nails.line(2)).andReturn().getResponse().getContentAsString();

        receiveAll(shop, sent).andExpect(status().isOk());
        stock(shop, nails).andExpect(jsonPath("$.stock").value(3000)).andExpect(jsonPath("$.stockValueCents").value(1000));
    }

    @Test
    void shortReceiptRecordsLossWithReason() throws Exception {
        var shop = shop();
        var nails = stocked(shop, "Clavos", "NONE", "{\"quantity\":10000,\"totalCostCents\":10000}");
        var sent = send(shop, nails.line(10)).andReturn().getResponse().getContentAsString();
        var line = JsonPath.<String>read(sent, "$.lines[0].id");
        String transfer = JsonPath.read(sent, "$.id");

        receive(shop, shop.owner().session(), transfer, "{\"lineId\":\"%s\",\"quantity\":9000}".formatted(line))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("REASON_REQUIRED"));
        receive(shop, shop.owner().session(), transfer, "{\"lineId\":\"%s\",\"quantity\":9000,\"reason\":\"Se rompió\"}".formatted(line))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RECEIVED_SHORT"))
                .andExpect(jsonPath("$.lines[0].reason").value("Se rompió"));
        assertStock(shop, shop.mercado(), nails, 9000);
        var today = LocalDate.now(ZoneId.of("America/Lima")).toString();
        mvc.perform(get("/api/v1/businesses/{b}/branches/{br}/reports/losses", shop.owner().businessId(), shop.mercado())
                        .param("from", today).param("to", today).cookie(shop.owner().session()))
                .andExpect(jsonPath("$.valueCents").value(1000))
                .andExpect(jsonPath("$.reasons[0].reason").value("TRANSFER_LOSS"));
    }

    @Test
    void lotsArriveWithTheirExpiry() throws Exception {
        var shop = shop();
        var syrup = stocked(shop, "Jarabe", "LOT", "{\"quantity\":5000,\"lotCode\":\"L1\",\"expiresOn\":\"2099-03-01\",\"totalCostCents\":5000}");
        var sent = send(shop, syrup.line(3)).andReturn().getResponse().getContentAsString();

        receiveAll(shop, sent).andExpect(status().isOk());
        var lots = tenancy.open(shop.owner().businessId()).jdbc().queryForList(
                """
                SELECT l.code, l.expires_on::text AS expires, b.quantity FROM stock_balance b JOIN stock_lot l ON l.id = b.lot_id
                JOIN stock_location loc ON loc.id = b.location_id WHERE loc.branch_id = ?::uuid AND b.quantity > 0
                """, shop.mercado());
        assertThat(lots).singleElement().satisfies(lot -> {
            assertThat(lot.get("code")).isEqualTo("L1");
            assertThat(lot.get("expires")).isEqualTo("2099-03-01");
            assertThat(lot.get("quantity")).isEqualTo(3000L);
        });
    }

    @Test
    void serialMovesToDestination() throws Exception {
        var shop = shop();
        var phone = stocked(shop, "Celular", "SERIAL", "{\"quantity\":2000,\"serials\":[\"S-1\",\"S-2\"]}");
        var sent = send(shop, phone.line("S-1")).andReturn().getResponse().getContentAsString();

        receive(shop, shop.owner().session(), JsonPath.read(sent, "$.id"),
                "{\"lineId\":\"%s\",\"quantity\":1000,\"serials\":[\"S-1\"]}".formatted(JsonPath.<String>read(sent, "$.lines[0].id")))
                .andExpect(status().isOk());
        var where = tenancy.open(shop.owner().businessId()).jdbc().queryForObject(
                "SELECT loc.branch_id::text FROM stock_serial s JOIN stock_location loc ON loc.id = s.location_id WHERE s.serial = 'S-1'", String.class);
        assertThat(where).isEqualTo(shop.mercado());
    }

    @Test
    void missingSerialIsLost() throws Exception {
        var shop = shop();
        var phone = stocked(shop, "Celular", "SERIAL", "{\"quantity\":2000,\"serials\":[\"S-1\",\"S-2\"]}");
        var sent = send(shop, "{\"productId\":\"%s\",\"presentationId\":\"%s\",\"quantity\":2000,\"serials\":[\"S-1\",\"S-2\"]}"
                .formatted(phone.id(), phone.presentationId())).andReturn().getResponse().getContentAsString();

        receive(shop, shop.owner().session(), JsonPath.read(sent, "$.id"),
                "{\"lineId\":\"%s\",\"quantity\":1000,\"serials\":[\"S-2\"],\"reason\":\"No vino en la caja\"}".formatted(JsonPath.<String>read(sent, "$.lines[0].id")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lines[0].missingSerials[0]").value("S-1"));
        var lost = tenancy.open(shop.owner().businessId()).jdbc().queryForObject("SELECT status FROM stock_serial WHERE serial = 'S-1'", String.class);
        assertThat(lost).isEqualTo("OUT");
        assertStock(shop, shop.mercado(), phone, 1000);
    }

    @Test
    void receivingTwiceIsConflict() throws Exception {
        var shop = shop();
        var nails = stocked(shop, "Clavos", "NONE", "{\"quantity\":10000}");
        var sent = send(shop, nails.line(4)).andReturn().getResponse().getContentAsString();

        receiveAll(shop, sent).andExpect(status().isOk());
        receiveAll(shop, sent).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("TRANSFER_CLOSED"));
        assertStock(shop, shop.mercado(), nails, 4000);
    }

    @Test
    void cancellingReceivedIsConflict() throws Exception {
        var shop = shop();
        var nails = stocked(shop, "Clavos", "NONE", "{\"quantity\":10000}");
        var sent = send(shop, nails.line(4)).andReturn().getResponse().getContentAsString();
        receiveAll(shop, sent).andExpect(status().isOk());

        mvc.perform(signed(post("/api/v1/businesses/{b}/transfers/{t}/cancel", shop.owner().businessId(), JsonPath.<String>read(sent, "$.id")), shop.owner().session()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TRANSFER_CLOSED"));
    }

    @Test
    void managerOfAnotherBranchCannotReceive() throws Exception {
        var shop = shop();
        var nails = stocked(shop, "Clavos", "NONE", "{\"quantity\":10000}");
        var manager = worker(shop.owner(), "MANAGER");
        var sent = send(shop, nails.line(4)).andReturn().getResponse().getContentAsString();

        receive(shop, manager, JsonPath.read(sent, "$.id"), "{\"lineId\":\"%s\",\"quantity\":4000}".formatted(JsonPath.<String>read(sent, "$.lines[0].id")))
                .andExpect(status().isForbidden());
        assertStock(shop, shop.mercado(), nails, 0);
    }

    @Test
    void sendAndReceiveInOneStep() throws Exception {
        var shop = shop();
        var nails = stocked(shop, "Clavos", "NONE", "{\"quantity\":10000}");

        sendAs(shop, shop.owner().session(), shop.centro(), shop.mercado(), true, UUID.randomUUID().toString(), nails.line(4))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("RECEIVED"))
                .andExpect(jsonPath("$.closedByName").value("Ana María Quispe"));
        assertStock(shop, shop.mercado(), nails, 4000);
    }

    @Test
    void receivingMoreThanSentIs422() throws Exception {
        var shop = shop();
        var nails = stocked(shop, "Clavos", "NONE", "{\"quantity\":10000}");
        var sent = send(shop, nails.line(4)).andReturn().getResponse().getContentAsString();
        String transfer = JsonPath.read(sent, "$.id");

        receive(shop, shop.owner().session(), transfer, "{\"lineId\":\"%s\",\"quantity\":5000}".formatted(JsonPath.<String>read(sent, "$.lines[0].id")))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("RECEIVED_TOO_MUCH"));
        receive(shop, shop.owner().session(), transfer).andExpect(status().isBadRequest());
    }

    @Test
    void listShowsOnlyMyBranches() throws Exception {
        var shop = shop();
        var nails = stocked(shop, "Clavos", "NONE", "{\"quantity\":10000}");
        send(shop, nails.line(1)).andExpect(status().isCreated());
        var manager = worker(shop.owner(), "MANAGER");

        mvc.perform(get("/api/v1/businesses/{b}/transfers", shop.owner().businessId()).cookie(shop.owner().session()))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].code").value("T-000001"))
                .andExpect(jsonPath("$[0].lineCount").value(1));
        mvc.perform(get("/api/v1/businesses/{b}/transfers", shop.owner().businessId()).param("status", "RECEIVED").cookie(shop.owner().session()))
                .andExpect(jsonPath("$.length()").value(0));
        // The manager works at the origin, so they see it; a cashier may not list transfers at all.
        mvc.perform(get("/api/v1/businesses/{b}/transfers", shop.owner().businessId()).cookie(manager))
                .andExpect(jsonPath("$.length()").value(1));
        mvc.perform(get("/api/v1/businesses/{b}/transfers", shop.owner().businessId()).cookie(worker(shop.owner(), "CASHIER")))
                .andExpect(status().isForbidden());
    }

    @Test
    void transferOfOtherBranchesIsNotFound() throws Exception {
        var shop = shop();
        var nails = stocked(shop, "Clavos", "NONE", "{\"quantity\":10000}");
        tenancy.open(shop.owner().businessId()).jdbc().update("UPDATE business_capacity SET branches = 3");
        var third = mvc.perform(signed(post("/api/v1/businesses/{id}/branches", shop.owner().businessId()), shop.owner().session()).content("{\"name\":\"Feria\"}"))
                .andReturn().getResponse().getContentAsString();
        var sent = id(sendAs(shop, shop.owner().session(), shop.centro(), JsonPath.read(third, "$.id"), false, UUID.randomUUID().toString(), nails.line(1)));
        var managerOfMercado = managerAt(shop, shop.mercado());

        mvc.perform(get("/api/v1/businesses/{b}/transfers/{t}", shop.owner().businessId(), sent).cookie(managerOfMercado))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/businesses/{b}/transfers/{t}", shop.owner().businessId(), sent).cookie(shop.owner().session()))
                .andExpect(status().isOk());
    }

    @Test
    void productDetailByBranch() throws Exception {
        var shop = shop();
        var nails = stocked(shop, "Clavos", "NONE", "{\"quantity\":10000}");
        receiveAll(shop, send(shop, nails.line(4)).andReturn().getResponse().getContentAsString()).andExpect(status().isOk());

        mvc.perform(get("/api/v1/businesses/{id}/products/{p}", shop.owner().businessId(), nails.id()).param("branchId", shop.mercado()).cookie(shop.owner().session()))
                .andExpect(jsonPath("$.stock").value(4000))
                .andExpect(jsonPath("$.variants[0].stock").value(4000));
        mvc.perform(get("/api/v1/businesses/{id}/products/{p}", shop.owner().businessId(), nails.id()).param("branchId", shop.centro()).cookie(shop.owner().session()))
                .andExpect(jsonPath("$.stock").value(6000));
        stock(shop, nails).andExpect(jsonPath("$.stock").value(10000));
        mvc.perform(get("/api/v1/businesses/{id}/products/{p}", shop.owner().businessId(), nails.id()).param("branchId", shop.mercado())
                        .cookie(worker(shop.owner(), "CASHIER")))
                .andExpect(status().isNotFound());
    }

    @Test
    void inTransitIsShownApartFromStock() throws Exception {
        var shop = shop();
        var nails = stocked(shop, "Clavos", "NONE", "{\"quantity\":10000}");
        send(shop, nails.line(4)).andExpect(status().isCreated());

        stock(shop, nails).andExpect(jsonPath("$.stock").value(6000)).andExpect(jsonPath("$.inTransit").value(4000));
        mvc.perform(get("/api/v1/businesses/{id}/products/{p}", shop.owner().businessId(), nails.id()).param("branchId", shop.mercado()).cookie(shop.owner().session()))
                .andExpect(jsonPath("$.stock").value(0))
                .andExpect(jsonPath("$.inTransit").value(4000));
    }

    @Test
    void costHiddenWithoutCostView() throws Exception {
        var shop = shop();
        var nails = stocked(shop, "Clavos", "NONE", "{\"quantity\":10000,\"totalCostCents\":3000}");
        var sent = id(send(shop, nails.line(4)));
        var manager = worker(shop.owner(), "MANAGER");

        mvc.perform(get("/api/v1/businesses/{b}/transfers/{t}", shop.owner().businessId(), sent).cookie(manager))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.valueCents").doesNotExist());
        mvc.perform(get("/api/v1/businesses/{b}/transfers/{t}", shop.owner().businessId(), sent).cookie(shop.owner().session()))
                .andExpect(jsonPath("$.valueCents").value(1200));
    }

    // ---- helpers ----

    /** A manager whose only branch is {@code branchId}. */
    Cookie managerAt(Shop shop, String branchId) throws Exception {
        var roles = mvc.perform(get("/api/v1/businesses/{id}/roles", shop.owner().businessId()).cookie(shop.owner().session()))
                .andReturn().getResponse().getContentAsString();
        String roleId = JsonPath.<List<String>>read(roles, "$[?(@.templateCode=='MANAGER')].id").getFirst();
        var phone = nextPhone();
        var added = mvc.perform(signed(post("/api/v1/businesses/{id}/staff", shop.owner().businessId()), shop.owner().session())
                        .content("""
                                {"firstNames":"Rosa","paternalSurname":"Huamán","maternalSurname":"Cárdenas","phone":"%s","roleId":"%s","branchIds":["%s"]}
                                """.formatted(phone, roleId, branchId)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String temporary = JsonPath.read(added, "$.temporaryPassword");
        var session = login(phone, temporary);
        mvc.perform(signed(post("/api/v1/auth/password"), session)
                        .content("{\"currentPassword\":\"%s\",\"newPassword\":\"%s\"}".formatted(temporary, NEW_PASSWORD)))
                .andExpect(status().isNoContent());
        return session;
    }

    ResultActions receive(Shop shop, Cookie session, String transferId, String... lines) throws Exception {
        return mvc.perform(signed(post("/api/v1/businesses/{b}/transfers/{t}/receive", shop.owner().businessId(), transferId), session)
                .content("{\"lines\":[%s]}".formatted(String.join(",", lines))));
    }

    ResultActions receiveAll(Shop shop, String sent) throws Exception {
        List<String> lineIds = JsonPath.read(sent, "$.lines[*].id");
        List<Integer> quantities = JsonPath.read(sent, "$.lines[*].quantity");
        var lines = new String[lineIds.size()];
        for (var index = 0; index < lines.length; index++) {
            lines[index] = "{\"lineId\":\"%s\",\"quantity\":%d}".formatted(lineIds.get(index), quantities.get(index));
        }
        return receive(shop, shop.owner().session(), JsonPath.read(sent, "$.id"), lines);
    }

    void assertStock(Shop shop, String branchId, Item item, long expected) {
        var quantity = tenancy.open(shop.owner().businessId()).jdbc().queryForObject(
                """
                SELECT coalesce(sum(b.quantity), 0) FROM stock_balance b JOIN stock_location loc ON loc.id = b.location_id
                WHERE loc.branch_id = ?::uuid AND b.product_id = ?::uuid
                """, Long.class, branchId, item.id());
        assertThat(quantity).as("stock at branch").isEqualTo(expected);
    }

    Shop shop() throws Exception {
        var owner = registerBusiness();
        tenancy.open(owner.businessId()).jdbc().update("UPDATE business_capacity SET branches = 2");
        var added = mvc.perform(signed(post("/api/v1/businesses/{id}/branches", owner.businessId()), owner.session()).content("{\"name\":\"Mercado\"}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return new Shop(owner, branch(owner), JsonPath.read(added, "$.id"));
    }

    Item stocked(Shop shop, String name, String tracking, String stock) throws Exception {
        var owner = shop.owner();
        var created = mvc.perform(signed(post("/api/v1/businesses/{id}/products", owner.businessId()), owner.session())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content("""
                                {"kind":"PRODUCT","name":"%s","unit":"UNIT","tracking":"%s",%s"requiresPrescription":false,
                                 "presentations":[{"name":"Unidad","factor":1000,"priceCents":500}]}
                                """.formatted(name, tracking, "SERIAL".equals(tracking) ? "\"serialKind\":\"GENERIC\"," : "")))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(created, "$.id");
        var movement = stock.substring(0, stock.length() - 1) + ",\"productId\":\"%s\",\"branchId\":\"%s\",\"action\":\"OPENING\"}".formatted(id, shop.centro());
        mvc.perform(signed(post("/api/v1/businesses/{id}/stock-movements", owner.businessId()), owner.session())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content(movement))
                .andExpect(status().isCreated());
        return item(shop, id);
    }

    Item item(Shop shop, String id) throws Exception {
        var detail = mvc.perform(get("/api/v1/businesses/{id}/products/{p}", shop.owner().businessId(), id).cookie(shop.owner().session()))
                .andReturn().getResponse().getContentAsString();
        return new Item(id, JsonPath.read(detail, "$.presentations[0].id"));
    }

    ResultActions stock(Shop shop, Item item) throws Exception {
        return mvc.perform(get("/api/v1/businesses/{id}/products/{p}", shop.owner().businessId(), item.id()).cookie(shop.owner().session()));
    }

    ResultActions send(Shop shop, String... lines) throws Exception {
        return sendAs(shop, shop.owner().session(), shop.centro(), shop.mercado(), false, UUID.randomUUID().toString(), lines);
    }

    ResultActions sendAs(Shop shop, Cookie session, String from, String to, boolean receiveNow, String key, String... lines) throws Exception {
        return mvc.perform(signed(post("/api/v1/businesses/{b}/transfers", shop.owner().businessId()), session)
                .header("Idempotency-Key", key)
                .content("{\"fromBranchId\":\"%s\",\"toBranchId\":\"%s\",\"note\":\"Lo lleva Juan\",\"receiveNow\":%s,\"lines\":[%s]}"
                        .formatted(from, to, receiveNow, String.join(",", lines))));
    }

    static String id(ResultActions result) throws Exception {
        return JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.id");
    }
}
