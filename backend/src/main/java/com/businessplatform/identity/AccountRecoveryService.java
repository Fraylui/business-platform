package com.businessplatform.identity;

import java.util.Optional;
import java.util.UUID;

/** Recovers access through a confirmed email address or a temporary password from the business. */
public interface AccountRecoveryService {

    /** Works in the background so the response never reveals whether the account exists. */
    void requestPasswordReset(String phone);

    void confirmPasswordReset(String token, String newPassword);

    /** A stolen session alone cannot redirect recovery messages to another inbox. */
    void requestEmailChange(AuthenticatedPerson person, String currentPassword, String email);

    void startEmailVerification(UUID personId, String email);

    void confirmEmail(String token);

    Optional<String> confirmedEmail(UUID personId);

    /** The new password works once: the person must replace it, and every open session ends. */
    String issueTemporaryPassword(UUID personId);
}
