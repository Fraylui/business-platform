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
        var before = tenancy.openPoolCount();

        assertThat(tenancy.closePoolsUnusedSince(Instant.now().minusSeconds(3600))).isZero();
        assertThat(tenancy.closePoolsUnusedSince(Instant.now().plusSeconds(1))).isPositive();
        assertThat(tenancy.openPoolCount()).isLessThan(before);

        var reopened = tenancy.open(owner.businessId()).jdbc().queryForObject("SELECT 1", Integer.class);
        assertThat(reopened).isEqualTo(1);
    }
}
