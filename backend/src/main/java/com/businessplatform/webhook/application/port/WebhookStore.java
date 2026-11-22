package com.businessplatform.webhook.application.port;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

public interface WebhookStore {

    record Endpoint(UUID id, String url, List<String> eventTypes, boolean enabled, Instant createdAt) {}

    record Delivery(UUID id, UUID endpointId, String url, UUID eventId, String eventType, String status, int attempts, Integer responseCode, Instant lastAttemptAt) {}

    /** A delivery taken to be sent now, with what is needed to build and sign it. */
    record Due(UUID id, UUID endpointId, String url, byte[] secretSealed, UUID eventId, String eventType, String body, int attempts) {}

    <T> T inTransaction(UUID businessId, Supplier<T> work);

    List<Endpoint> endpoints(UUID businessId);

    int count(UUID businessId);

    void insert(UUID businessId, UUID id, String url, byte[] secretSealed, List<String> eventTypes, UUID createdBy);

    boolean setEnabled(UUID businessId, UUID endpointId, boolean enabled);

    boolean delete(UUID businessId, UUID endpointId);

    Optional<byte[]> secretOf(UUID businessId, UUID endpointId);

    /** Queues a delivery to every enabled address that asked for this event type; says how many were queued. */
    int enqueue(UUID businessId, UUID eventId, String eventType, String body);

    /** Takes up to {@code limit} due deliveries and leases them for a while, so no other worker sends them too. */
    List<Due> takeDue(UUID businessId, int limit, Instant leaseUntil);

    void succeeded(UUID businessId, UUID deliveryId, int responseCode);

    void failed(UUID businessId, UUID deliveryId, Integer responseCode, Instant nextAttemptAt);

    void gaveUp(UUID businessId, UUID deliveryId, Integer responseCode);

    List<Delivery> recent(UUID businessId, int limit);
}
