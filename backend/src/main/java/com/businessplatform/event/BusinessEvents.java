package com.businessplatform.event;

import java.util.Map;
import java.util.UUID;

/**
 * Records events. Call it inside the transaction that makes the change: if the change is rolled back, so is the event,
 * and consumers hear about it only after the commit.
 */
public interface BusinessEvents {

    void publish(UUID businessId, NewEvent event);

    /** Keep the payload small and free of personal data a consumer does not need: ids, amounts, counts. */
    record NewEvent(String type, String subjectType, UUID subjectId, UUID actorId, UUID branchId, Map<String, Object> payload) {

        public NewEvent {
            payload = payload == null ? Map.of() : Map.copyOf(payload);
        }
    }
}
