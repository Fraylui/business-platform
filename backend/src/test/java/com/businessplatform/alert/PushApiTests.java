package com.businessplatform.alert;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.businessplatform.PlatformIntegrationTest;
import com.businessplatform.alert.application.AlertDispatcher;
import com.businessplatform.alert.domain.WebPushCrypto;
import com.jayway.jsonpath.JsonPath;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

class PushApiTests extends PlatformIntegrationTest {

    @Autowired
    private AlertDispatcher dispatcher;

    @Autowired
    private JdbcTemplate control;

    private record Received(String authorization, String encoding, int length) {}

    @Test
    void newAlertsReachThePhoneOnceADayWithoutPrivateDetails() throws Exception {
        var received = new CopyOnWriteArrayList<Received>();
        var answer = new AtomicInteger(201);
        var server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        server.createContext("/push", exchange -> {
            var body = exchange.getRequestBody().readAllBytes();
            received.add(new Received(exchange.getRequestHeaders().getFirst("Authorization"), exchange.getRequestHeaders().getFirst("Content-Encoding"), body.length));
            exchange.sendResponseHeaders(answer.get(), -1);
            exchange.close();
        });
        server.start();
        try {
            var owner = registerBusiness();
            mvc.perform(signed(put("/api/v1/businesses/{id}/alert-settings", owner.businessId()), owner.session())
                            .content("{\"lowStock\":true,\"expiring\":true,\"overdueCreditDays\":30,\"walletPending\":true,\"supplierDueDays\":3,\"layawayOverdue\":true,\"workOrderLate\":true}"))
                    .andExpect(status().isNoContent());
            var milk = item(owner, "Leche Gloria");

            var key = JsonPath.<String>read(mvc.perform(get("/api/v1/push/key").cookie(owner.session())).andReturn().getResponse().getContentAsString(), "$.publicKey");
            assertThat(Base64.getUrlDecoder().decode(key)).hasSize(65);
            var phone = WebPushCrypto.newKeys();
            var auth = Base64.getUrlEncoder().withoutPadding().encodeToString(new byte[16]);
            var endpoint = "http://localhost:%d/push/abc".formatted(server.getAddress().getPort());
            subscribe(owner, "https://evil.example/collect", phone.publicKey(), auth).andExpect(status().isUnprocessableContent());
            subscribe(owner, endpoint, "bm90LWEta2V5", auth).andExpect(status().isUnprocessableContent());
            subscribe(owner, endpoint, phone.publicKey(), auth).andExpect(status().isNoContent());

            dispatcher.dispatch();
            assertThat(received).hasSize(1);
            assertThat(received.getFirst().authorization()).startsWith("vapid t=").contains(", k=" + key);
            assertThat(received.getFirst().encoding()).isEqualTo("aes128gcm");
            assertThat(received.getFirst().length()).isGreaterThan(86);
            dispatcher.dispatch();
            assertThat(received).hasSize(1);

            mvc.perform(signed(put("/api/v1/businesses/{id}/alert-settings", owner.businessId()), owner.session())
                            .content("{\"lowStock\":true,\"expiring\":true,\"overdueCreditDays\":30,\"walletPending\":true,\"supplierDueDays\":3,\"layawayOverdue\":true,\"workOrderLate\":true,\"dailySummaryHour\":0}"))
                    .andExpect(status().isNoContent());
            dispatcher.dispatch();
            assertThat(received).hasSize(2);

            answer.set(410);
            mvc.perform(signed(post("/api/v1/businesses/{id}/sales", owner.businessId()), owner.session())
                            .header("Idempotency-Key", UUID.randomUUID().toString())
                            .content("{\"branchId\":\"%s\",\"payment\":{\"method\":\"YAPE\",\"walletConfirmed\":false},\"lines\":[%s]}".formatted(branch(owner), milk)))
                    .andExpect(status().isCreated());
            dispatcher.dispatch();
            assertThat(received).hasSize(3);
            assertThat(control.queryForObject("SELECT count(*) FROM push_subscription", Long.class)).isZero();

            answer.set(201);
            subscribe(owner, endpoint, phone.publicKey(), auth).andExpect(status().isNoContent());
            mvc.perform(signed(post("/api/v1/push/subscription-removals"), owner.session()).content("{\"endpoint\":\"%s\"}".formatted(endpoint)))
                    .andExpect(status().isNoContent());
            assertThat(control.queryForObject("SELECT count(*) FROM push_subscription", Long.class)).isZero();
            mvc.perform(get("/api/v1/push/key")).andExpect(status().isUnauthorized());
        } finally {
            server.stop(0);
        }
    }

    private org.springframework.test.web.servlet.ResultActions subscribe(Owner owner, String endpoint, String p256dh, String auth) throws Exception {
        return mvc.perform(signed(post("/api/v1/push/subscriptions"), owner.session())
                .content("{\"endpoint\":\"%s\",\"keys\":{\"p256dh\":\"%s\",\"auth\":\"%s\"}}".formatted(endpoint, p256dh, auth)));
    }

    /** A product below its minimum, so the business has something to be told; returns a sale line for it. */
    private String item(Owner owner, String name) throws Exception {
        var created = mvc.perform(signed(post("/api/v1/businesses/{id}/products", owner.businessId()), owner.session())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content("""
                                {"kind":"PRODUCT","name":"%s","unit":"UNIT","tracking":"NONE","minimumStock":5000,"requiresPrescription":false,
                                 "presentations":[{"name":"Unidad","factor":1000,"priceCents":500}]}
                                """.formatted(name)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        var id = JsonPath.<String>read(created, "$.id");
        mvc.perform(signed(post("/api/v1/businesses/{id}/stock-movements", owner.businessId()), owner.session())
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .content("{\"productId\":\"%s\",\"branchId\":\"%s\",\"action\":\"OPENING\",\"quantity\":3000}".formatted(id, branch(owner))))
                .andExpect(status().isCreated());
        var detail = mvc.perform(get("/api/v1/businesses/{id}/products/{p}", owner.businessId(), id).cookie(owner.session()))
                .andReturn().getResponse().getContentAsString();
        return "{\"productId\":\"%s\",\"presentationId\":\"%s\",\"quantity\":1000,\"seenPriceCents\":500}".formatted(id, JsonPath.<String>read(detail, "$.presentations[0].id"));
    }

    private String branch(Owner owner) throws Exception {
        var branches = mvc.perform(get("/api/v1/businesses/{id}/branches", owner.businessId()).cookie(owner.session()))
                .andReturn().getResponse().getContentAsString();
        return JsonPath.<List<String>>read(branches, "$[*].id").getFirst();
    }
}
