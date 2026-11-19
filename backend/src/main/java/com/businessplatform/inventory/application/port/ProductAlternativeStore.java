package com.businessplatform.inventory.application.port;

import java.util.List;
import java.util.UUID;

public interface ProductAlternativeStore {

    boolean allActive(UUID businessId, List<UUID> productIds);

    void replace(UUID businessId, UUID productId, List<UUID> alternativeIds);

    List<UUID> alternativesOf(UUID businessId, UUID productId);
}
