package com.businessplatform.tenancy;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * @param serverUrl JDBC address of the database server, ending in a slash
 * @param adminUsername role allowed to create business databases
 * @param credentialKey Base64 key of 32 bytes that encrypts each business's database password
 * @param idlePoolTimeout how long a business may go unused before its connections and maintenance thread are released
 * @param migrationThreads how many business databases are brought up to date at the same time
 */
@ConfigurationProperties("platform.tenancy")
record TenancyProperties(
        String serverUrl,
        String adminUsername,
        String adminPassword,
        String credentialKey,
        @DefaultValue("2") int connectionsPerBusiness,
        @DefaultValue("30") int openBusinessPools,
        @DefaultValue("PT15M") Duration idlePoolTimeout,
        @DefaultValue("4") int migrationThreads) {}
