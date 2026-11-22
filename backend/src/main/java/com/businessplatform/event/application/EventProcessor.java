package com.businessplatform.event.application;

import com.businessplatform.event.EventConsumer;
import com.businessplatform.event.application.port.EventStore;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Hands each event to every consumer, one event per transaction: the consumer's database work and the move of its
 * reading position commit together. A failing consumer waits longer each time and pauses after ten failures in a row,
 * without holding back the others.
 */
@Service
public class EventProcessor {

    static final List<Duration> BACKOFF = List.of(Duration.ofMinutes(1), Duration.ofMinutes(5), Duration.ofMinutes(30), Duration.ofHours(2));
    static final int PAUSE_AFTER = 10;
    /** A bound per round, so one busy business never starves the rest. */
    static final int EVENTS_PER_ROUND = 500;

    private static final Logger log = LoggerFactory.getLogger(EventProcessor.class);

    private final EventStore store;
    private final List<EventConsumer> consumers;
    private final Clock clock;
    private final Set<UUID> running = ConcurrentHashMap.newKeySet();
    private final Set<UUID> dirty = ConcurrentHashMap.newKeySet();
    private final ExecutorService workers = Executors.newVirtualThreadPerTaskExecutor();

    public EventProcessor(EventStore store, List<EventConsumer> consumers, Clock clock) {
        this.store = store;
        this.consumers = List.copyOf(consumers);
        this.clock = clock;
    }

    /** Called after a commit that recorded events: processes them soon, on a background thread. */
    public void wake(UUID businessId) {
        if (consumers.isEmpty()) {
            return;
        }
        dirty.add(businessId);
        if (running.add(businessId)) {
            workers.submit(() -> runWhileDirty(businessId));
        }
    }

    private void runWhileDirty(UUID businessId) {
        try {
            while (dirty.remove(businessId)) {
                drain(businessId);
            }
        } catch (RuntimeException exception) {
            log.warn("Could not process the events of business {}", businessId, exception);
        } finally {
            running.remove(businessId);
            if (dirty.contains(businessId)) {
                wake(businessId);
            }
        }
    }

    /** Processes what is pending for every consumer of one business; returns how many events were handled. */
    public int drain(UUID businessId) {
        var handled = 0;
        for (var consumer : consumers) {
            handled += drain(businessId, consumer);
        }
        return handled;
    }

    private int drain(UUID businessId, EventConsumer consumer) {
        var handled = 0;
        while (handled < EVENTS_PER_ROUND) {
            Step step;
            try {
                step = store.inTransaction(businessId, () -> step(businessId, consumer));
            } catch (RuntimeException exception) {
                fail(businessId, consumer, exception);
                return handled;
            }
            if (step != Step.HANDLED) {
                return handled;
            }
            handled++;
        }
        return handled;
    }

    private enum Step { HANDLED, NOTHING }

    private Step step(UUID businessId, EventConsumer consumer) {
        var cursor = store.lockCursor(businessId, consumer.name());
        if (cursor.isEmpty()) {
            return Step.NOTHING;
        }
        var position = cursor.get();
        if (position.paused() || (position.retryAt() != null && position.retryAt().isAfter(clock.instant()))) {
            return Step.NOTHING;
        }
        var event = store.next(businessId, position.lastEventId());
        if (event.isEmpty()) {
            return Step.NOTHING;
        }
        consumer.handle(businessId, event.get());
        store.advance(businessId, consumer.name(), event.get().id());
        return Step.HANDLED;
    }

    private void fail(UUID businessId, EventConsumer consumer, RuntimeException exception) {
        log.warn("Consumer {} failed in business {}", consumer.name(), businessId, exception);
        store.inTransaction(businessId, () -> {
            var cursor = store.lockCursor(businessId, consumer.name());
            var failures = cursor.map(EventStore.Cursor::failures).orElse(0) + 1;
            var wait = BACKOFF.get(Math.min(failures, BACKOFF.size()) - 1);
            var message = String.valueOf(exception.getMessage());
            store.recordFailure(businessId, consumer.name(), message.length() > 500 ? message.substring(0, 500) : message, clock.instant().plus(wait), failures >= PAUSE_AFTER);
            return null;
        });
    }

    /** Events older than this are removed; nothing else depends on them. */
    public static final Duration KEEP = Duration.ofDays(90);

    public int clean(UUID businessId) {
        return store.inTransaction(businessId, () -> store.deleteOlderThan(businessId, clock.instant().minus(KEEP)));
    }
}
