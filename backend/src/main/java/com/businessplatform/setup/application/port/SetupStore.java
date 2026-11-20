package com.businessplatform.setup.application.port;

import com.businessplatform.setup.domain.SetupModels.SetupChange;
import com.businessplatform.setup.domain.SetupModels.SetupChoices;
import com.businessplatform.setup.domain.SetupModels.SetupFacts;
import java.util.UUID;

public interface SetupStore {

    SetupFacts facts(UUID businessId);

    SetupChoices choices(UUID businessId);

    /** Applies the change to the current choices under a lock and records who made it. */
    void change(UUID businessId, UUID actorId, SetupChange change);
}
