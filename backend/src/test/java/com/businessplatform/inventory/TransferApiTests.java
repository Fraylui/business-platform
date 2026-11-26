package com.businessplatform.inventory;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.businessplatform.PlatformIntegrationTest;
import com.businessplatform.tenancy.TenancyService;
import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;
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

    // ---- helpers ----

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
