package com.businessplatform.setup.application;

import com.businessplatform.setup.application.port.SetupStore;
import com.businessplatform.setup.domain.SetupModels.SetupChange;
import com.businessplatform.setup.domain.SetupModels.SetupView;
import com.businessplatform.team.AccessContext;
import org.springframework.stereotype.Service;

/** The quick-start list on the owner's home. Only whoever configures the business sees or changes it. */
@Service
public class SetupUseCases {

    private final SetupStore store;

    public SetupUseCases(SetupStore store) {
        this.store = store;
    }

    public SetupView view(AccessContext context) {
        var businessId = context.businessId();
        return SetupView.of(store.facts(businessId), store.choices(businessId));
    }

    public SetupView change(AccessContext context, SetupChange change) {
        var businessId = context.businessId();
        store.saveChoices(businessId, context.personId(), change.applyTo(store.choices(businessId)));
        return view(context);
    }
}
