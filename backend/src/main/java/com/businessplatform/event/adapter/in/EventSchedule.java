package com.businessplatform.event.adapter.in;

import com.businessplatform.event.application.EventProcessor;
import com.businessplatform.tenancy.TenancyService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * A safety net: commits wake the processor right away, and this sweep catches what a restart or a failure left behind,
 * only in businesses that are already awake, so quiet ones stay idle.
 */
@Component
class EventSchedule {

    private static final Logger log = LoggerFactory.getLogger(EventSchedule.class);

    private final EventProcessor processor;
    private final TenancyService tenancy;

    EventSchedule(EventProcessor processor, TenancyService tenancy) {
        this.processor = processor;
        this.tenancy = tenancy;
    }

    @Scheduled(fixedDelayString = "${platform.events.sweep-every:PT5M}", initialDelayString = "${platform.events.sweep-every:PT5M}")
    void sweep() {
        tenancy.inBackground(() -> tenancy.openBusinesses().forEach(businessId -> {
            try {
                processor.drain(businessId);
            } catch (RuntimeException exception) {
                log.warn("Event sweep failed for business {}", businessId, exception);
            }
        }));
    }

    @Scheduled(cron = "${platform.events.clean-cron:0 30 3 * * *}", zone = "America/Lima")
    void clean() {
        tenancy.inBackground(() -> tenancy.openBusinesses().forEach(businessId -> {
            try {
                processor.clean(businessId);
            } catch (RuntimeException exception) {
                log.warn("Event cleanup failed for business {}", businessId, exception);
            }
        }));
    }
}
