package com.businessplatform.category;

import com.businessplatform.category.domain.BusinessCapability;
import java.util.UUID;

/**
 * Turns paid extras on and off for a business. Only the platform calls it (billing and the internal panel), after
 * the business pays or stops paying; the business's own settings cannot.
 */
public interface PaidExtras {

    void grant(UUID businessId, BusinessCapability extra, UUID actorId);

    void revoke(UUID businessId, BusinessCapability extra, UUID actorId);
}
