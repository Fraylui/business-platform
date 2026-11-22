package com.businessplatform.webhook.application;

import com.businessplatform.event.BusinessEvent;
import com.businessplatform.event.EventConsumer;
import com.businessplatform.tenancy.SecretSealer;
import com.businessplatform.webhook.application.port.WebhookSender;
import com.businessplatform.webhook.application.port.WebhookStore;
import com.businessplatform.webhook.domain.WebhookRules;
import java.time.Clock;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.databind.json.JsonMapper;

/**
 * Queues a delivery for each event an address asked for, inside the event's transaction, and sends what is due outside
 * of any transaction, so a slow address never holds the database. Each delivery succeeds, waits for its next try or
 * gives up on its own.
 */
@Service
public class WebhookDispatcher implements EventConsumer {

    private static final Logger LOG = LoggerFactory.getLogger(WebhookDispatcher.class);
    private static final JsonMapper JSON = JsonMapper.builder().build();
    static final int BATCH = 20;
    static final Duration LEASE = Duration.ofMinutes(2);

    private final WebhookStore store;
    private final WebhookSender sender;
    private final SecretSealer sealer;
    private final Clock clock;
    private final Set<UUID> running = ConcurrentHashMap.newKeySet();
    private final ExecutorService workers = Executors.newVirtualThreadPerTaskExecutor();

    public WebhookDispatcher(WebhookStore store, WebhookSender sender, SecretSealer sealer, Clock clock) {
        this.store = store;
        this.sender = sender;
        this.sealer = sealer;
        this.clock = clock;
    }

    @Override
    public String name() {
        return "webhooks";
    }

    @Override
    public void handle(UUID businessId, BusinessEvent event) {
        if (!WebhookRules.EVENT_TYPES.contains(event.type())) {
            return;
        }
        if (store.enqueue(businessId, event.id(), event.type(), body(event)) > 0) {
            // The queued rows are visible to the sender only after this transaction commits.
            if (TransactionSynchronizationManager.isSynchronizationActive()) {
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        soon(businessId);
                    }
                });
            } else {
                soon(businessId);
            }
        }
    }

    static String body(BusinessEvent event) {
        var body = new LinkedHashMap<String, Object>();
        body.put("id", event.id().toString());
        body.put("type", event.type());
        body.put("occurredAt", event.occurredAt() == null ? null : event.occurredAt().toString());
        body.put("subject", Map.of("type", event.subjectType(), "id", event.subjectId().toString()));
        body.put("branchId", event.branchId() == null ? null : event.branchId().toString());
        body.put("data", event.payload());
        return JSON.writeValueAsString(body);
    }

    /** Sends shortly after the event's transaction commits, on a background thread; the sweep catches anything missed. */
    void soon(UUID businessId) {
        workers.submit(() -> {
            try {
                send(businessId);
            } catch (RuntimeException failure) {
                LOG.warn("Webhooks of business {} could not be sent", businessId, failure);
            }
        });
    }

    /** Sends every delivery that is due in one business, in small batches; returns how many were attempted. */
    public int send(UUID businessId) {
        if (!running.add(businessId)) {
            return 0;
        }
        try {
            var attempted = 0;
            while (true) {
                var due = store.inTransaction(businessId, () -> store.takeDue(businessId, BATCH, clock.instant().plus(LEASE)));
                if (due.isEmpty()) {
                    return attempted;
                }
                for (var delivery : due) {
                    attempt(businessId, delivery);
                    attempted++;
                }
            }
        } finally {
            running.remove(businessId);
        }
    }

    private void attempt(UUID businessId, WebhookStore.Due delivery) {
        String secret;
        try {
            secret = sealer.open(delivery.secretSealed(), context(businessId, delivery.endpointId()));
        } catch (RuntimeException broken) {
            store.gaveUp(businessId, delivery.id(), null);
            return;
        }
        var result = sender.post(delivery.url(), delivery.body(), headers(secret, delivery.eventId().toString(), delivery.eventType(), delivery.body()));
        if (result.delivered()) {
            store.succeeded(businessId, delivery.id(), result.responseCode());
            return;
        }
        var wait = WebhookRules.retryAfter(delivery.attempts() + 1);
        if (wait == null) {
            store.gaveUp(businessId, delivery.id(), result.responseCode());
        } else {
            store.failed(businessId, delivery.id(), result.responseCode(), clock.instant().plus(wait));
        }
    }

    Map<String, String> headers(String secret, String eventId, String eventType, String body) {
        return Map.of(
                "Darrev-Signature", WebhookRules.signature(secret, clock.instant().getEpochSecond(), body),
                "Darrev-Event-Id", eventId,
                "Darrev-Event-Type", eventType);
    }

    static String context(UUID businessId, UUID endpointId) {
        return "webhook:" + businessId + ":" + endpointId;
    }
}
