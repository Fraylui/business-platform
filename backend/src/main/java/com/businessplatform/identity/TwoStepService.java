package com.businessplatform.identity;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** A second proof of identity, using codes from an authenticator application. */
public interface TwoStepService {

    record Enrollment(String secret, String setupUri) {}

    boolean isActive(UUID personId);

    /** Returns a short-lived token when the person must still prove the second step. */
    Optional<String> startChallenge(UUID personId);

    /** Returns the person once the code is accepted, so a session can be opened. */
    UUID completeChallenge(String challengeToken, String code);

    Enrollment beginSetup(AuthenticatedPerson person, String currentPassword);

    /** Returns the recovery codes. This is the only moment they can be read. */
    List<String> confirmSetup(AuthenticatedPerson person, String code);

    void disable(AuthenticatedPerson person, String currentPassword, String code);

    /** For a person with two steps on, checks a fresh code before something sensitive. Without two steps it does nothing. */
    void confirmCode(UUID personId, String code);
}
