package com.businessplatform.security;

/** Routes used before a session exists. They are open, so they get the strictest request limit. */
final class PublicActions {

    static final String[] PATHS = {
        "/api/v1/auth/login",
        "/api/v1/auth/login/two-step",
        "/api/v1/auth/password-reset/request",
        "/api/v1/auth/password-reset/confirm",
        "/api/v1/auth/email/verify",
        "/api/v1/onboarding/businesses"
    };

    /** Information the registration form needs before the person has an account. */
    static final String[] READS = {"/api/v1/business-categories"};

    private PublicActions() {}
}
