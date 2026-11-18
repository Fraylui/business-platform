package com.businessplatform.team;

import com.businessplatform.identity.AuthenticatedPerson;
import java.util.UUID;

/** The single place that decides who can enter a business and what they can do there. */
public interface BusinessAccess {

    AccessContext require(AuthenticatedPerson person, UUID businessId, Permission permission);

    /** A business the person does not belong to looks exactly like one that does not exist. */
    AccessContext enter(AuthenticatedPerson person, UUID businessId);
}
