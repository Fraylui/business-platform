package com.businessplatform.category;

import java.util.Set;
import java.util.UUID;

/**
 * Turns paid extras on and off for a business. Only the platform calls it (billing and the internal panel), after
 * the business pays or stops paying; the business's own settings cannot.
 */
public interface PaidExtras {

    void grant(UUID businessId, PaidExtra extra, UUID actorId);

    void revoke(UUID businessId, PaidExtra extra, UUID actorId);

    /** The extras the business has on now. */
    Set<PaidExtra> granted(UUID businessId);
}
