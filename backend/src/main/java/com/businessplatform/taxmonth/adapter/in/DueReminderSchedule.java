package com.businessplatform.taxmonth.adapter.in;

import com.businessplatform.taxmonth.application.DueReminders;
import com.businessplatform.tenancy.TenancyService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Every morning in Lima, the due-date reminders; one business failing never stops the rest. */
@Component
class DueReminderSchedule {

    private static final Logger LOG = LoggerFactory.getLogger(DueReminderSchedule.class);

    private final DueReminders reminders;
    private final TenancyService tenancy;

    DueReminderSchedule(DueReminders reminders, TenancyService tenancy) {
        this.reminders = reminders;
        this.tenancy = tenancy;
    }

    @Scheduled(cron = "${platform.tax-month.remind-cron:0 0 9 * * *}", zone = "America/Lima")
    void remind() {
        tenancy.inBackground(() -> {
            var sent = 0;
            for (var businessId : tenancy.activeBusinesses()) {
                try {
                    reminders.remind(businessId);
                    sent++;
                } catch (RuntimeException failure) {
                    LOG.warn("The tax due reminder failed for business {}", businessId, failure);
                }
            }
            LOG.info("Tax due reminders checked in {} businesses", sent);
        });
    }
}
