package com.businessplatform.einvoice.adapter.in;

import com.businessplatform.einvoice.application.ReceiptDispatcher;
import com.businessplatform.einvoice.application.port.EInvoiceStore;
import com.businessplatform.tenancy.TenancyService;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Retries what the tax office has not answered: every minute in businesses in use, and every half hour in businesses
 * nobody has opened but that still have receipts waiting, so a deadline never passes while a shop is closed.
 */
@Component
class EInvoiceSchedule {

    private static final Logger LOG = LoggerFactory.getLogger(EInvoiceSchedule.class);

    private final ReceiptDispatcher dispatcher;
    private final EInvoiceStore store;
    private final TenancyService tenancy;

    EInvoiceSchedule(ReceiptDispatcher dispatcher, EInvoiceStore store, TenancyService tenancy) {
        this.dispatcher = dispatcher;
        this.store = store;
        this.tenancy = tenancy;
    }

    @Scheduled(fixedDelayString = "${platform.einvoice.retry-every:PT1M}", initialDelayString = "${platform.einvoice.retry-every:PT1M}")
    void sendInOpenBusinesses() {
        tenancy.inBackground(() -> {
            var pending = Set.copyOf(store.businessesWithPendingWork());
            tenancy.openBusinesses().stream().filter(pending::contains).forEach(this::sendQuietly);
        });
    }

    @Scheduled(fixedDelayString = "${platform.einvoice.sweep-every:PT30M}", initialDelayString = "${platform.einvoice.sweep-every:PT30M}")
    void sendInQuietBusinesses() {
        tenancy.inBackground(() -> store.businessesWithPendingWork().forEach(this::sendQuietly));
    }

    private void sendQuietly(UUID businessId) {
        try {
            dispatcher.send(businessId);
        } catch (RuntimeException failure) {
            LOG.warn("Sending electronic receipts failed for business {}", businessId, failure);
        }
    }
}
