package com.businessplatform.category.adapter.out;

import com.businessplatform.audit.AuditLog;
import com.businessplatform.category.application.port.CapabilityStore;
import com.businessplatform.category.domain.BusinessCapability;
import com.businessplatform.tenancy.TenancyService;
import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Repository;

@Repository
class JdbcCapabilityStore implements CapabilityStore {

    private final TenancyService tenancy;
    private final AuditLog audit;

    JdbcCapabilityStore(TenancyService tenancy, AuditLog audit) {
        this.tenancy = tenancy;
        this.audit = audit;
    }

    @Override
    public Set<BusinessCapability> enabled(UUID businessId) {
        var capabilities = EnumSet.noneOf(BusinessCapability.class);
        tenancy.open(businessId)
                .jdbc()
                .queryForList("SELECT capability FROM business_capability", String.class)
                .forEach(capability -> capabilities.add(BusinessCapability.valueOf(capability)));
        return capabilities;
    }

    @Override
    public void replace(UUID businessId, UUID actorId, Set<BusinessCapability> capabilities, String auditAction) {
        var database = tenancy.open(businessId);
        database.transaction().executeWithoutResult(status -> {
            var jdbc = database.jdbc();
            jdbc.update("DELETE FROM business_capability");
            capabilities.forEach(capability ->
                    jdbc.update("INSERT INTO business_capability (capability) VALUES (?)", capability.name()));
            audit.recordByUser(jdbc, actorId, auditAction, "business", businessId.toString());
        });
    }
}
