package com.businessplatform.taxregistry.adapter.in;

import com.businessplatform.taxregistry.application.RegistryImport;
import java.util.concurrent.Executors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Reloads the registry once a week at dawn (Sunday 03:00 Lima by default), and once at start when it is empty, for
 * example after a crash, since the table is unlogged. Turned off where nobody should download 395 MB: tests and laptops.
 */
@Component
class RegistrySchedule {

    private final RegistryImport registry;
    private final boolean enabled;

    RegistrySchedule(RegistryImport registry, @Value("${platform.ruc-registry.enabled:true}") boolean enabled) {
        this.registry = registry;
        this.enabled = enabled;
    }

    @Scheduled(cron = "${platform.ruc-registry.cron:0 0 3 * * SUN}", zone = "America/Lima")
    void weekly() {
        if (enabled) {
            registry.run();
        }
    }

    @EventListener(ApplicationReadyEvent.class)
    void loadWhenEmpty() {
        if (enabled && registry.isEmpty()) {
            // In the background: the server starts serving at once, and lookups simply find nothing until the load ends.
            Executors.newVirtualThreadPerTaskExecutor().execute(registry::run);
        }
    }
}
