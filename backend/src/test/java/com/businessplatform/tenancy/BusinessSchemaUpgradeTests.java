package com.businessplatform.tenancy;

import static org.assertj.core.api.Assertions.assertThat;

import com.businessplatform.PlatformIntegrationTest;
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
}
