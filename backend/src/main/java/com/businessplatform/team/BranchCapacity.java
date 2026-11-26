package com.businessplatform.team;

import java.util.UUID;

/** How many branches a business may have and how many it has. The platform sets the first from its panel. */
public interface BranchCapacity {

    int allowed(UUID businessId);

    int used(UUID businessId);

    /** Refuses fewer than the branches the business already has. */
    void setAllowed(UUID businessId, int branches);
}
