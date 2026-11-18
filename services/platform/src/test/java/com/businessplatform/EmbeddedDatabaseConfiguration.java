package com.businessplatform;

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.io.IOException;
import java.io.UncheckedIOException;
import javax.sql.DataSource;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;

/** Runs the tests against a real PostgreSQL 18 process, without needing Docker. */
@TestConfiguration(proxyBeanMethods = false)
public class EmbeddedDatabaseConfiguration {

    private static final EmbeddedPostgres DATABASE = start();

    private static EmbeddedPostgres start() {
        try {
            return EmbeddedPostgres.builder().start();
        } catch (IOException exception) {
            throw new UncheckedIOException("Could not start the embedded database", exception);
        }
    }

    @Bean
    DataSource dataSource() {
        return DATABASE.getPostgresDatabase();
    }
}
