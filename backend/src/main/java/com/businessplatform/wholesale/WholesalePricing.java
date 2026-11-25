package com.businessplatform.wholesale;

import com.businessplatform.team.AccessContext;
import com.businessplatform.wholesale.WholesaleModels.CustomerType;
import com.businessplatform.wholesale.WholesaleModels.PriceTier;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** What other modules may ask about wholesale prices. */
public interface WholesalePricing {

    /** What the counter needs, also without internet: every tier by presentation and every kind of customer. */
    record WholesaleSnapshot(Map<UUID, List<PriceTier>> tiersByPresentation, List<CustomerType> types) {}

    /** Refuses unless the person may give customers a type and the type exists; a null type is always fine. */
    void requireAssignable(AccessContext context, UUID typeId);
}
