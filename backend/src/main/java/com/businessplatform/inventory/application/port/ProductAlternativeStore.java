package com.businessplatform.inventory.application.port;

import java.util.List;
import java.util.UUID;

public interface ProductAlternativeStore {

    /** An alternative as the product screen shows it. */
    record ChosenAlternative(UUID id, String name, String brand) {}

    boolean allActive(UUID businessId, List<UUID> productIds);

    boolean anyControlled(UUID businessId, List<UUID> productIds);

    void replace(UUID businessId, UUID productId, List<UUID> alternativeIds);

    List<ChosenAlternative> alternativesOf(UUID businessId, UUID productId);
}
