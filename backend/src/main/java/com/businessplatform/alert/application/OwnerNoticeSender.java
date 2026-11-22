package com.businessplatform.alert.application;

import com.businessplatform.alert.OwnerNotices;
import com.businessplatform.alert.application.port.AlertStore;
import com.businessplatform.alert.application.port.PushSender;
import com.businessplatform.alert.application.port.PushSender.Outcome;
import com.businessplatform.alert.application.port.PushStore;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/** Pushes a message to every phone the business's owners turned notifications on for. A failed phone never stops the rest. */
@Service
class OwnerNoticeSender implements OwnerNotices {

    private static final Logger LOG = LoggerFactory.getLogger(OwnerNoticeSender.class);

    private final AlertStore alerts;
    private final PushStore subscriptions;
    private final PushSender sender;

    OwnerNoticeSender(AlertStore alerts, PushStore subscriptions, PushSender sender) {
        this.alerts = alerts;
        this.subscriptions = subscriptions;
        this.sender = sender;
    }

    @Override
    public void tellOwners(UUID businessId, String title, String body, String url) {
        for (var personId : alerts.owners(businessId)) {
            for (var subscription : subscriptions.of(personId)) {
                try {
                    var outcome = sender.send(subscription, title, body, url);
                    if (outcome == Outcome.GONE) {
                        subscriptions.forget(subscription.id());
                    } else if (outcome == Outcome.DELIVERED) {
                        subscriptions.markSent(subscription.id());
                    }
                } catch (RuntimeException failure) {
                    LOG.warn("A rule notice could not reach one phone", failure);
                }
            }
        }
    }
}
