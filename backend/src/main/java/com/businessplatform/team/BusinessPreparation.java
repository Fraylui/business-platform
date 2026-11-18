package com.businessplatform.team;

import com.businessplatform.identity.PersonProfile;
import java.util.UUID;

/** Leaves a new business ready to work: main branch, starting roles and its owner. */
public interface BusinessPreparation {

    void prepareBusiness(UUID businessId, PersonProfile owner);
}
