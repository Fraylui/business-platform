package com.businessplatform.category.application.port;

import com.businessplatform.category.domain.BrandAccent;
import java.util.UUID;

/** How one business looks to its people. */
public interface AppearanceStore {

    BrandAccent accent(UUID businessId);

    void changeAccent(UUID businessId, UUID actorId, BrandAccent accent);
}
