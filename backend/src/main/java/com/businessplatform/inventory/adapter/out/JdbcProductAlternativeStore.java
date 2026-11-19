package com.businessplatform.inventory.adapter.out;

import com.businessplatform.inventory.application.port.ProductAlternativeStore;
import com.businessplatform.tenancy.TenancyService;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Repository;

@Repository
class JdbcProductAlternativeStore implements ProductAlternativeStore {

    private final TenancyService tenancy;

    JdbcProductAlternativeStore(TenancyService tenancy) {
        this.tenancy = tenancy;
    }

    @Override
    public boolean allActive(UUID businessId, List<UUID> productIds) {
        var marks = String.join(", ", Collections.nCopies(productIds.size(), "?"));
        var found = tenancy.open(businessId).jdbc().queryForObject(
                "SELECT count(*) FROM product WHERE status = 'ACTIVE' AND id IN (%s)".formatted(marks), Integer.class, productIds.toArray());
        return found != null && found == productIds.size();
    }

    @Override
    public void replace(UUID businessId, UUID productId, List<UUID> alternativeIds) {
        var database = tenancy.open(businessId);
        database.transaction().executeWithoutResult(status -> {
            var jdbc = database.jdbc();
            jdbc.update("DELETE FROM product_alternative WHERE product_id = ?", productId);
            for (var position = 0; position < alternativeIds.size(); position++) {
                jdbc.update(
                        "INSERT INTO product_alternative (product_id, alternative_id, position) VALUES (?, ?, ?)",
                        productId, alternativeIds.get(position), position);
            }
        });
    }

    @Override
    public List<UUID> alternativesOf(UUID businessId, UUID productId) {
        return tenancy.open(businessId).jdbc().queryForList(
                "SELECT alternative_id FROM product_alternative WHERE product_id = ? ORDER BY position", UUID.class, productId);
    }
}
