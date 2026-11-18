package com.businessplatform.tenancy;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * @param serverUrl JDBC address of the database server, ending in a slash
 * @param adminUsername role allowed to create business databases
 * @param credentialKey Base64 key of 32 bytes that encrypts each business's database password
 */
@ConfigurationProperties("platform.tenancy")
record TenancyProperties(
        String serverUrl,
        String adminUsername,
        String adminPassword,
        String credentialKey,
        @DefaultValue("2") int connectionsPerBusiness,
        @DefaultValue("30") int openBusinessPools) {}
