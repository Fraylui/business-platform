package com.businessplatform.sales.application.port;

import com.businessplatform.sales.domain.ComboModels.ComboGroup;
import com.businessplatform.sales.domain.ComboModels.ComboGroupRequest;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

public interface ComboStore {

    /** The product as a menu needs it: its name, whether it is a service and whether it is active. */
    record ComboProduct(UUID id, String name, boolean service, boolean active) {}

    <T> T inTransaction(UUID businessId, Supplier<T> work);

    boolean combosEnabled(UUID businessId);

    Optional<ComboProduct> product(UUID businessId, UUID productId);

    void lockProduct(UUID businessId, UUID productId);

    /** True when the product is an option of some menu. */
    boolean usedAsOption(UUID businessId, UUID productId);

    List<ComboGroup> groups(UUID businessId, UUID comboId);

    void replace(UUID businessId, UUID comboId, List<ComboGroupRequest> groups);
}
