package com.businessplatform.category.application.port;

import com.businessplatform.category.domain.BusinessCapability;
import java.util.Set;
import java.util.UUID;

/** The abilities turned on in one business. */
public interface CapabilityStore {

    Set<BusinessCapability> enabled(UUID businessId);

    void replace(UUID businessId, UUID actorId, Set<BusinessCapability> capabilities, String auditAction);
}
