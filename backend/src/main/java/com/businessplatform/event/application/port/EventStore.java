package com.businessplatform.event.application.port;

import com.businessplatform.event.BusinessEvent;
import com.businessplatform.event.BusinessEvents.NewEvent;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

public interface EventStore {

    void insert(UUID businessId, NewEvent event);

    <T> T inTransaction(UUID businessId, Supplier<T> work);

    /**
     * Locks the consumer's reading position for this transaction, or empty when another worker holds it. A consumer
     * seen for the first time starts with no position.
     */
    Optional<Cursor> lockCursor(UUID businessId, String consumer);

    /**
     * The event after this one. With no position yet, only the last hour counts: a consumer added later does not
     * replay months of sales, and the event that woke it up is never skipped.
     */
    Optional<BusinessEvent> next(UUID businessId, UUID afterId);

    void advance(UUID businessId, String consumer, UUID eventId);

    void recordFailure(UUID businessId, String consumer, String error, Instant retryAt, boolean pause);

    int deleteOlderThan(UUID businessId, Instant cutoff);

    record Cursor(UUID lastEventId, int failures, Instant retryAt, boolean paused) {}
}
