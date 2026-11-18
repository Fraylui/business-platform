package com.businessplatform.identity;

import java.util.UUID;

/** The person behind the current request, as proven by a valid server-side session. */
public record AuthenticatedPerson(UUID personId, UUID sessionId, boolean mustChangePassword) {}
