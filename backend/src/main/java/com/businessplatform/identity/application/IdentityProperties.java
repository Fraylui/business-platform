package com.businessplatform.identity.application;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties("platform.identity")
public record IdentityProperties(
        @DefaultValue("12") int minimumPasswordLength,
        @DefaultValue("12h") Duration sessionIdleTimeout,
        @DefaultValue("72h") Duration sessionAbsoluteTimeout,
        @DefaultValue("5") int maximumFailedAttempts,
        @DefaultValue("15m") Duration lockDuration) {}
