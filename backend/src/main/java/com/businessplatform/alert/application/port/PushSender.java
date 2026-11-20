package com.businessplatform.alert.application.port;

import com.businessplatform.alert.application.port.PushStore.Subscription;

/** Sends one notification to one phone through its push service. */
public interface PushSender {

    enum Outcome {
        DELIVERED,
        /** The phone removed the permission or the subscription expired: it must be forgotten. */
        GONE,
        FAILED
    }

    Outcome send(Subscription subscription, String title, String body, String url);

    String publicKey();

    /** Only well-known push services are ever contacted, so a subscription cannot point the server anywhere else. */
    boolean acceptsEndpoint(String endpoint);
}
