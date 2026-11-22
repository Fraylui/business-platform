package com.businessplatform.webhook.adapter.in;

import com.businessplatform.tenancy.TenancyService;
import com.businessplatform.webhook.application.WebhookDispatcher;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Retries due webhook deliveries every minute, only in businesses already awake. */
@Component
class WebhookSchedule {

    private static final Logger LOG = LoggerFactory.getLogger(WebhookSchedule.class);

    private final WebhookDispatcher dispatcher;
    private final TenancyService tenancy;

    WebhookSchedule(WebhookDispatcher dispatcher, TenancyService tenancy) {
        this.dispatcher = dispatcher;
        this.tenancy = tenancy;
    }

    @Scheduled(fixedDelayString = "${platform.webhooks.retry-every:PT1M}", initialDelayString = "${platform.webhooks.retry-every:PT1M}")
    void retry() {
        tenancy.inBackground(() -> tenancy.openBusinesses().forEach(businessId -> {
            try {
                dispatcher.send(businessId);
            } catch (RuntimeException failure) {
                LOG.warn("Webhook retries failed for business {}", businessId, failure);
            }
        }));
    }
}
