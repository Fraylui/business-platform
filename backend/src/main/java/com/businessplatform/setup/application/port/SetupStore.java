package com.businessplatform.setup.application.port;

import com.businessplatform.setup.domain.SetupModels.SetupChoices;
import com.businessplatform.setup.domain.SetupModels.SetupFacts;
import java.util.UUID;

public interface SetupStore {

    SetupFacts facts(UUID businessId);

    SetupChoices choices(UUID businessId);

    void saveChoices(UUID businessId, UUID actorId, SetupChoices choices);
}
