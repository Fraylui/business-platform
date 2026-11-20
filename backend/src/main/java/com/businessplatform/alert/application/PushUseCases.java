package com.businessplatform.alert.application;

import com.businessplatform.alert.application.port.PushSender;
import com.businessplatform.alert.application.port.PushStore;
import com.businessplatform.alert.domain.WebPushCrypto;
import com.businessplatform.common.DomainException;
import com.businessplatform.common.DomainException.Kind;
import java.util.UUID;
import org.springframework.stereotype.Service;

/** A person allows notifications on a phone or computer, and can take that back at any time. */
@Service
public class PushUseCases {

    private final PushStore store;
    private final PushSender sender;

    public PushUseCases(PushStore store, PushSender sender) {
        this.store = store;
        this.sender = sender;
    }

    public String publicKey() {
        return sender.publicKey();
    }

    /** Only subscriptions of known push services with valid keys are kept. */
    public void subscribe(UUID personId, String endpoint, String p256dh, String auth) {
        if (endpoint == null || !sender.acceptsEndpoint(endpoint) || !WebPushCrypto.validSubscriberKeys(p256dh, auth)) {
            throw new DomainException(Kind.UNPROCESSABLE, "INVALID_SUBSCRIPTION", "Este navegador no permite avisos. Prueba con Chrome o Safari actualizado.");
        }
        store.save(personId, endpoint, p256dh, auth);
    }

    public void unsubscribe(UUID personId, String endpoint) {
        store.remove(personId, endpoint);
    }
}
