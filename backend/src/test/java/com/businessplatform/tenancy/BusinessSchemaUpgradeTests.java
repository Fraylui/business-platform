package com.businessplatform.tenancy;

import static org.assertj.core.api.Assertions.assertThat;

import com.businessplatform.PlatformIntegrationTest;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class BusinessSchemaUpgradeTests extends PlatformIntegrationTest {

    @Autowired
    private TenancyService tenancy;

    @Test
    void existingBusinessesReceiveNewDatabaseChanges() throws Exception {
        var owner = registerBusiness();

        tenancy.migrate(owner.businessId(), "classpath:db/tenant", "classpath:db/tenant-upgrade-test");

        var tables = tenancy.open(owner.businessId()).jdbc().queryForObject(
                "SELECT count(*) FROM information_schema.tables WHERE table_name = 'upgrade_check'", Integer.class);
        assertThat(tables).isEqualTo(1);
    }

    @Test
    void updatingAllBusinessesIsSafeToRepeat() throws Exception {
        registerBusiness();

        assertThat(tenancy.migrateActiveBusinesses()).isPositive();
        assertThat(tenancy.migrateActiveBusinesses()).isPositive();
    }

    @Test
    void anIdleBusinessReleasesItsConnectionsAndReopensWhenUsedAgain() throws Exception {
        var owner = registerBusiness();
        tenancy.open(owner.businessId()).jdbc().queryForObject("SELECT 1", Integer.class);

        tenancy.closePoolsUnusedSince(Instant.now().minusSeconds(3600));
        assertThat(tenancy.isOpen(owner.businessId())).isTrue();
        // A pool with a connection in use is left open on purpose; other background work in the suite
        // may hold one for a moment, so keep sweeping briefly until the pool is free.
        var deadline = Instant.now().plusSeconds(10);
        while (tenancy.isOpen(owner.businessId()) && Instant.now().isBefore(deadline)) {
            tenancy.closePoolsUnusedSince(Instant.now().plusSeconds(1));
            if (tenancy.isOpen(owner.businessId())) {
                Thread.sleep(100);
            }
        }
        assertThat(tenancy.isOpen(owner.businessId())).isFalse();

        var reopened = tenancy.open(owner.businessId()).jdbc().queryForObject("SELECT 1", Integer.class);
        assertThat(reopened).isEqualTo(1);
    }

    @Test
    void backgroundWorkDoesNotKeepABusinessAwake() throws Exception {
        var owner = registerBusiness();
        tenancy.open(owner.businessId()).jdbc().queryForObject("SELECT 1", Integer.class);
        var cutoff = Instant.now().plusMillis(500);
        Thread.sleep(600);

        tenancy.inBackground(() -> tenancy.open(owner.businessId()).jdbc().queryForObject("SELECT 1", Integer.class));
        tenancy.closePoolsUnusedSince(cutoff);

        assertThat(tenancy.isOpen(owner.businessId())).isFalse();
    }
}
