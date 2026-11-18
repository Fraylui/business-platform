package com.businessplatform.tenancy;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/** Brings every existing business up to date each time a new version of the server starts. */
@Component
class BusinessSchemaUpdater implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(BusinessSchemaUpdater.class);

    private final TenancyService tenancy;

    BusinessSchemaUpdater(TenancyService tenancy) {
        this.tenancy = tenancy;
    }

    @Override
    public void run(ApplicationArguments arguments) {
        log.info("Business databases up to date: {}", tenancy.migrateActiveBusinesses());
    }
}
