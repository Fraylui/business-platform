package com.businessplatform.event.adapter.in;

import com.businessplatform.event.BusinessEvent;
import com.businessplatform.event.EventConsumer;
import java.io.IOException;
import java.time.Duration;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.http.MediaType;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * Open screens of each business, told when something happened so they reload their own data. It sends only the kind
 * of event and the branch: never amounts or names, so a screen learns nothing its person could not already ask for.
 */
@Component
class LiveChannel implements EventConsumer {

    static final Duration TIMEOUT = Duration.ofMinutes(30);
    /** A business with more open screens than this is misusing the channel; the oldest are not dropped, new ones wait. */
    static final int MAX_PER_BUSINESS = 50;

    private final Map<UUID, Set<SseEmitter>> screens = new ConcurrentHashMap<>();

    SseEmitter open(UUID businessId) {
        var open = screens.computeIfAbsent(businessId, id -> ConcurrentHashMap.newKeySet());
        if (open.size() >= MAX_PER_BUSINESS) {
            var refused = new SseEmitter(0L);
            refused.complete();
            return refused;
        }
        var emitter = new SseEmitter(TIMEOUT.toMillis());
        open.add(emitter);
        Runnable forget = () -> forget(businessId, emitter);
        emitter.onCompletion(forget);
        emitter.onTimeout(forget);
        emitter.onError(error -> forget.run());
        return emitter;
    }

    private void forget(UUID businessId, SseEmitter emitter) {
        screens.computeIfPresent(businessId, (id, open) -> {
            open.remove(emitter);
            return open.isEmpty() ? null : open;
        });
    }

    @Override
    public String name() {
        return "live";
    }

    @Override
    public void handle(UUID businessId, BusinessEvent event) {
        var open = screens.get(businessId);
        if (open == null) {
            return;
        }
        var data = Map.of("type", event.type(), "branchId", event.branchId() == null ? "" : event.branchId().toString());
        for (var emitter : open) {
            send(businessId, emitter, SseEmitter.event().name("change").data(data, MediaType.APPLICATION_JSON));
        }
    }

    /** A comment line every half minute keeps proxies from closing a quiet connection. */
    @Scheduled(fixedDelay = 30_000)
    void keepAlive() {
        screens.forEach((businessId, open) -> open.forEach(emitter -> send(businessId, emitter, SseEmitter.event().comment("ok"))));
    }

    private void send(UUID businessId, SseEmitter emitter, SseEmitter.SseEventBuilder event) {
        try {
            emitter.send(event);
        } catch (IOException | IllegalStateException gone) {
            forget(businessId, emitter);
        }
    }

    int openScreens(UUID businessId) {
        var open = screens.get(businessId);
        return open == null ? 0 : open.size();
    }
}
