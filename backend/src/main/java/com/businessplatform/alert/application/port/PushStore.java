package com.businessplatform.alert.application.port;

import java.util.List;
import java.util.UUID;

/** Where each person allowed notifications. Lives with the people, outside any business. */
public interface PushStore {

    record Subscription(UUID id, UUID personId, String endpoint, String p256dh, String auth) {}

    /** The same phone subscribing again replaces its keys and owner. */
    void save(UUID personId, String endpoint, String p256dh, String auth);

    void remove(UUID personId, String endpoint);

    void forget(UUID subscriptionId);

    void markSent(UUID subscriptionId);

    List<Subscription> of(UUID personId);

    List<UUID> peopleWithSubscriptions();
}
