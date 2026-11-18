package com.businessplatform.identity;

import java.util.Optional;
import java.util.UUID;

/** Server-side sessions: revocable at once and validated without any external service. */
public interface SessionService {

    /** Returns the raw token. It is shown only to the browser and never stored. */
    String start(UUID personId);

    Optional<AuthenticatedPerson> resolve(String token);

    void revoke(UUID sessionId);
}
