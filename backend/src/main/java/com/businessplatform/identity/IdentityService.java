package com.businessplatform.identity;

import java.util.Optional;
import java.util.UUID;

/** People and their credentials, as seen by the other modules. */
public interface IdentityService {

    record NewPerson(String firstNames, String paternalSurname, String maternalSurname, String phone) {}

    record InvitedPerson(PersonProfile profile, Optional<String> temporaryPassword) {}

    UUID register(NewPerson person, String password);

    /** Reuses the identity when the phone already exists, so one person never needs two accounts. */
    InvitedPerson invite(NewPerson person);

    /** Removes an identity whose registration could not be completed. */
    void discardRegistration(UUID personId);

    PersonProfile profile(UUID personId);

    /** Gives the same answer for an unknown phone, a wrong password, or a locked account. */
    UUID authenticate(String phone, String password);

    void changePassword(AuthenticatedPerson person, String currentPassword, String newPassword);

    /**
     * Asks for the password again before something sensitive, such as handing over a tax certificate. Failures count
     * toward the same lock as signing in, so it cannot be used to guess a password.
     */
    void confirmPassword(UUID personId, String password);
}
