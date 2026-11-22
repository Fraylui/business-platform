package com.businessplatform;

import com.businessplatform.identity.MailSender;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.security.SecureRandom;
import java.util.Base64;
import org.springframework.boot.SpringApplication;
import org.springframework.context.support.GenericApplicationContext;

/** Starts the server on this computer with a temporary PostgreSQL 18, without Docker. */
public final class LocalPlatformApplication {

    private LocalPlatformApplication() {}

    public static void main(String[] args) throws Exception {
        var database = EmbeddedPostgres.builder().start();
        try (var connection = database.getPostgresDatabase().getConnection();
                var statement = connection.createStatement()) {
            statement.execute("CREATE DATABASE control");
        }
        var key = new byte[32];
        new SecureRandom().nextBytes(key);
        var serverUrl = "jdbc:postgresql://localhost:%d/".formatted(database.getPort());

        System.setProperty("DATABASE_URL", serverUrl + "control");
        System.setProperty("DATABASE_USERNAME", "postgres");
        System.setProperty("DATABASE_PASSWORD", "");
        System.setProperty("TENANT_DATABASE_SERVER_URL", serverUrl);
        System.setProperty("TENANT_DATABASE_ADMIN_USERNAME", "postgres");
        System.setProperty("TENANT_DATABASE_ADMIN_PASSWORD", "");
        System.setProperty("TENANT_CREDENTIAL_KEY", Base64.getEncoder().encodeToString(key));
        var twoStepKey = new byte[32];
        new SecureRandom().nextBytes(twoStepKey);
        System.setProperty("TWO_STEP_SECRET_KEY", Base64.getEncoder().encodeToString(twoStepKey));
        System.setProperty("CLIENT_IP_HEADER", "X-Forwarded-For");
        System.setProperty("RATE_LIMIT_SENSITIVE_PER_MINUTE", "1000");
        // A computer that is not a real shop never sends to SUNAT's real service: both roads go to its test service.
        // The automated tests point both at a closed port; the local server, used by people and journeys, uses SUNAT's test service.
        System.setProperty("platform.einvoice.test-url", "https://e-beta.sunat.gob.pe/ol-ti-itcpfegem-beta/billService");
        System.setProperty("platform.einvoice.production-url", "https://e-beta.sunat.gob.pe/ol-ti-itcpfegem-beta/billService");
        System.setProperty("platform.einvoice.timeout", "PT40S");
        System.setProperty("platform.einvoice.send-after-sale", "true");
        System.setProperty("platform.einvoice.retry-every", "PT1M");
        System.setProperty("platform.einvoice.sweep-every", "PT30M");
        // A laptop with 8 GB never downloads the 1.6 GB registry by itself.
        System.setProperty("platform.ruc-registry.enabled", "false");

        var application = new SpringApplication(PlatformApplication.class);
        application.addInitializers(context -> ((GenericApplicationContext) context).registerBean(
                "localMailOutbox",
                MailSender.class,
                () -> mail -> System.out.printf("%n[CORREO LOCAL] Para: %s | %s%n%s%n%n", mail.to(), mail.subject(), mail.text()),
                definition -> definition.setPrimary(true)));
        // Local only: opens /local/** (LocalTools) so browser journeys can turn on a paid extra, as the internal panel will.
        application.addInitializers(context -> {
            ((GenericApplicationContext) context).registerBean(local.LocalTools.class);
            ((GenericApplicationContext) context).registerBean("localOpenPaths", org.springframework.security.web.SecurityFilterChain.class,
                    local.LocalTools.OpenLocalPaths::new);
        });
        application.run(args);
    }
}
