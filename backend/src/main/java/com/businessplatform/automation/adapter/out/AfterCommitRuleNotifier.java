package com.businessplatform.automation.adapter.out;

import com.businessplatform.alert.OwnerNotices;
import com.businessplatform.automation.application.port.RuleNotifier;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Sends the phone notification once the notice is saved, on its own thread, so a slow push service never holds the
 * event's transaction open and a rolled-back event never reaches a phone.
 */
@Component
class AfterCommitRuleNotifier implements RuleNotifier {

    private static final Logger LOG = LoggerFactory.getLogger(AfterCommitRuleNotifier.class);
    private static final String INBOX = "/avisos";

    private final OwnerNotices owners;
    private final ExecutorService senders = Executors.newVirtualThreadPerTaskExecutor();

    AfterCommitRuleNotifier(OwnerNotices owners) {
        this.owners = owners;
    }

    @Override
    public void tellOwnersAfterCommit(UUID businessId, String title, String body) {
        Runnable send = () -> senders.submit(() -> {
            try {
                owners.tellOwners(businessId, title, body, INBOX);
            } catch (RuntimeException failure) {
                LOG.warn("Rule notice for business {} was not sent", businessId, failure);
            }
        });
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    send.run();
                }
            });
        } else {
            send.run();
        }
    }
}
