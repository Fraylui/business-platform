package com.businessplatform.webhook.application;

import com.businessplatform.common.DomainException;
import com.businessplatform.common.DomainException.Kind;
import com.businessplatform.team.AccessContext;
import com.businessplatform.team.Permission;
import com.businessplatform.tenancy.SecretSealer;
import com.businessplatform.webhook.application.port.WebhookSender;
import com.businessplatform.webhook.application.port.WebhookStore;
import com.businessplatform.webhook.application.port.WebhookStore.Delivery;
import com.businessplatform.webhook.application.port.WebhookStore.Endpoint;
import com.businessplatform.webhook.domain.WebhookRules;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;

/** The addresses a business connects, the secret each one gets once, a test send and the delivery history. */
@Service
public class WebhookUseCases {

    private static final int HISTORY = 50;

    private final WebhookStore store;
    private final WebhookSender sender;
    private final SecretSealer sealer;
    private final WebhookDispatcher dispatcher;
    private final SecureRandom random = new SecureRandom();

    public WebhookUseCases(WebhookStore store, WebhookSender sender, SecretSealer sealer, WebhookDispatcher dispatcher) {
        this.store = store;
        this.sender = sender;
        this.sealer = sealer;
        this.dispatcher = dispatcher;
    }

    /** A new address and the secret to check its signatures. The secret is shown only in this answer. */
    public record Created(Endpoint endpoint, String secret) {}

    public record TestResult(boolean delivered, Integer responseCode, boolean refused) {}

    public List<Endpoint> endpoints(AccessContext context) {
        requireConfigure(context);
        return store.endpoints(context.businessId());
    }

    public Created create(AccessContext context, String url, List<String> eventTypes) {
        requireConfigure(context);
        var address = WebhookRules.validatedUrl(url).toString();
        var events = WebhookRules.validatedEvents(eventTypes);
        var businessId = context.businessId();
        var secretBytes = new byte[32];
        random.nextBytes(secretBytes);
        var secret = "whsec_" + Base64.getUrlEncoder().withoutPadding().encodeToString(secretBytes);
        return store.inTransaction(businessId, () -> {
            if (store.count(businessId) >= WebhookRules.MAX_ENDPOINTS) {
                throw new DomainException(Kind.CONFLICT, "TOO_MANY_WEBHOOKS", "Puedes conectar hasta %d direcciones.".formatted(WebhookRules.MAX_ENDPOINTS));
            }
            // The seal is bound to the business and the address, so it cannot be copied to another row.
            var id = UUID.randomUUID();
            store.insert(businessId, id, address, sealer.seal(secret, WebhookDispatcher.context(businessId, id)), events, context.personId());
            var endpoint = store.endpoints(businessId).stream().filter(item -> item.id().equals(id)).findFirst().orElseThrow();
            return new Created(endpoint, secret);
        });
    }

    public void setEnabled(AccessContext context, UUID endpointId, boolean enabled) {
        requireConfigure(context);
        if (!store.setEnabled(context.businessId(), endpointId, enabled)) {
            throw DomainException.notFound();
        }
    }

    public void delete(AccessContext context, UUID endpointId) {
        requireConfigure(context);
        if (!store.delete(context.businessId(), endpointId)) {
            throw DomainException.notFound();
        }
    }

    /** Sends a "ping" right now and says what the address answered; nothing is queued or retried. */
    public TestResult test(AccessContext context, UUID endpointId) {
        requireConfigure(context);
        var businessId = context.businessId();
        var endpoint = store.endpoints(businessId).stream().filter(item -> item.id().equals(endpointId)).findFirst().orElseThrow(DomainException::notFound);
        var secret = sealer.open(store.secretOf(businessId, endpointId).orElseThrow(DomainException::notFound), WebhookDispatcher.context(businessId, endpointId));
        var eventId = UUID.randomUUID().toString();
        var body = "{\"id\":\"%s\",\"type\":\"ping\",\"data\":{}}".formatted(eventId);
        var result = sender.post(endpoint.url(), body, dispatcher.headers(secret, eventId, "ping", body));
        return new TestResult(result.delivered(), result.responseCode(), result.refused());
    }

    public List<Delivery> deliveries(AccessContext context) {
        requireConfigure(context);
        return store.recent(context.businessId(), HISTORY);
    }

    private static void requireConfigure(AccessContext context) {
        if (!context.owner() && !context.has(Permission.BUSINESS_CONFIGURE)) {
            throw DomainException.forbidden();
        }
    }
}
