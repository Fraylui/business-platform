package com.businessplatform.apikey;

import java.util.Optional;

/** Turns the key another system presents into the client it identifies, or nothing when it is unknown or revoked. */
public interface ApiKeyAuthenticator {

    Optional<ApiClient> authenticate(String presentedKey);
}
