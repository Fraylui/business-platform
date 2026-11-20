package com.businessplatform.alert.adapter.in;

import com.businessplatform.alert.application.AlertDispatcher;
import com.businessplatform.tenancy.TenancyService;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Sends the pending phone alerts every few minutes, without keeping quiet businesses awake. */
@Component
class AlertSchedule {

    private final AlertDispatcher dispatcher;
    private final TenancyService tenancy;

    AlertSchedule(AlertDispatcher dispatcher, TenancyService tenancy) {
        this.dispatcher = dispatcher;
        this.tenancy = tenancy;
    }

    @Scheduled(fixedDelayString = "${platform.push.dispatch-every:PT10M}", initialDelayString = "${platform.push.dispatch-after:PT2M}")
    void dispatch() {
        tenancy.inBackground(dispatcher::dispatch);
    }
}
