package com.businessplatform.webhook;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.businessplatform.PlatformIntegrationTest;
import com.businessplatform.event.BusinessEvent;
import com.businessplatform.tenancy.SecretSealer;
import com.businessplatform.webhook.application.WebhookDispatcher;
import com.businessplatform.webhook.application.port.WebhookSender;
import com.businessplatform.webhook.application.port.WebhookStore;
import com.businessplatform.webhook.domain.WebhookRules;
import com.jayway.jsonpath.JsonPath;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class WebhooksApiTests extends PlatformIntegrationTest {

    @Autowired
    WebhookStore store;

    @Autowired
    SecretSealer sealer;

    @Autowired
    Clock clock;

    /** Answers like a real server would, and remembers what it received. */
    static final class FakeServer implements WebhookSender {
        record Received(String url, String body, Map<String, String> headers) {}

        final List<Received> received = java.util.Collections.synchronizedList(new ArrayList<>());
        int answer = 200;

        @Override
        public Result post(String url, String body, Map<String, String> headers) {
            received.add(new Received(url, body, headers));
            return new Result(answer, false);
        }
    }

    @Test
    void aConnectedSystemGetsSignedEventsAndAFailedOneIsRetriedLater() throws Exception {
        var owner = registerBusiness();
        var created = mvc.perform(signed(post("/api/v1/businesses/{id}/webhooks", owner.businessId()), owner.session())
                        .content("{\"url\":\"https://hooks.example.com/darrev\",\"eventTypes\":[\"sale.completed\"]}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        var secret = JsonPath.<String>read(created, "$.secret");
        assertThat(secret).startsWith("whsec_");
        mvc.perform(get("/api/v1/businesses/{id}/webhooks", owner.businessId()).cookie(owner.session()))
                .andExpect(jsonPath("$[0].url").value("https://hooks.example.com/darrev"))
                .andExpect(jsonPath("$[0].secret").doesNotExist());

        var server = new FakeServer();
        var dispatcher = new WebhookDispatcher(store, server, sealer, clock);
        var sale = event("sale.completed", Map.of("totalCents", 3500));
        store.inTransaction(owner.businessId(), () -> {
            dispatcher.handle(owner.businessId(), sale);
            dispatcher.handle(owner.businessId(), event("cash.closed", Map.of()));
            return null;
        });
        awaitReceived(dispatcher, owner, server, 1);
        assertThat(server.received).hasSize(1);

        var received = server.received.getFirst();
        assertThat(received.headers()).containsEntry("Darrev-Event-Id", sale.id().toString()).containsEntry("Darrev-Event-Type", "sale.completed");
        var signature = received.headers().get("Darrev-Signature");
        var seconds = Long.parseLong(signature.substring(2, signature.indexOf(',')));
        assertThat(signature).isEqualTo(WebhookRules.signature(secret, seconds, received.body()));
        assertThat(JsonPath.<Integer>read(received.body(), "$.data.totalCents")).isEqualTo(3500);

        // The same event again is never queued twice; a server that fails gets the event later, not now.
        server.answer = 503;
        var second = event("sale.completed", Map.of("totalCents", 100));
        store.inTransaction(owner.businessId(), () -> {
            dispatcher.handle(owner.businessId(), sale);
            dispatcher.handle(owner.businessId(), second);
            return null;
        });
        awaitReceived(dispatcher, owner, server, 2);
        dispatcher.send(owner.businessId());
        assertThat(server.received).hasSize(2);
        mvc.perform(get("/api/v1/businesses/{id}/webhook-deliveries", owner.businessId()).cookie(owner.session()))
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].status").value("FAILED"))
                .andExpect(jsonPath("$[0].responseCode").value(503))
                .andExpect(jsonPath("$[1].status").value("SUCCEEDED"));
    }

    @Test
    void onlyPublicHttpsAddressesAndOnlyWhoConfiguresTheBusiness() throws Exception {
        var owner = registerBusiness();
        for (var url : List.of("http://hooks.example.com", "https://localhost/x", "https://10.0.0.1/x", "https://example.com:8443/x")) {
            var answer = mvc.perform(signed(post("/api/v1/businesses/{id}/webhooks", owner.businessId()), owner.session())
                            .content("{\"url\":\"%s\",\"eventTypes\":[\"sale.completed\"]}".formatted(url)))
                    .andReturn().getResponse().getStatus();
            assertThat(answer).as(url).isEqualTo(422);
        }
        var cashier = worker(owner, "CASHIER");
        mvc.perform(signed(post("/api/v1/businesses/{id}/webhooks", owner.businessId()), cashier)
                        .content("{\"url\":\"https://hooks.example.com\",\"eventTypes\":[\"sale.completed\"]}"))
                .andExpect(status().isForbidden());
    }

    /** Sending also starts on its own right after the commit, so the test waits for the result instead of racing it. */
    private static void awaitReceived(WebhookDispatcher dispatcher, Owner owner, FakeServer server, int count) throws InterruptedException {
        for (var attempt = 0; attempt < 50 && server.received.size() < count; attempt++) {
            dispatcher.send(owner.businessId());
            Thread.sleep(100);
        }
    }

    private static BusinessEvent event(String type, Map<String, Object> payload) {
        return new BusinessEvent(UUID.randomUUID(), type, Instant.now(), "sale", UUID.randomUUID(), null, null, payload);
    }
}
