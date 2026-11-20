package com.businessplatform.category.adapter.out;

import com.businessplatform.audit.AuditLog;
import com.businessplatform.category.application.port.AppearanceStore;
import com.businessplatform.category.domain.BrandAccent;
import com.businessplatform.tenancy.TenancyService;
import java.util.UUID;
import org.springframework.stereotype.Repository;

@Repository
class JdbcAppearanceStore implements AppearanceStore {

    private final TenancyService tenancy;
    private final AuditLog audit;

    JdbcAppearanceStore(TenancyService tenancy, AuditLog audit) {
        this.tenancy = tenancy;
        this.audit = audit;
    }

    @Override
    public BrandAccent accent(UUID businessId) {
        var accent = tenancy.open(businessId).jdbc().queryForObject("SELECT accent FROM business_appearance", String.class);
        return BrandAccent.valueOf(accent);
    }

    @Override
    public void changeAccent(UUID businessId, UUID actorId, BrandAccent accent) {
        var database = tenancy.open(businessId);
        database.transaction().executeWithoutResult(status -> {
            var jdbc = database.jdbc();
            jdbc.update("UPDATE business_appearance SET accent = ?", accent.name());
            audit.recordByUser(jdbc, actorId, "business.appearance_changed", "business", businessId.toString());
        });
    }
}
