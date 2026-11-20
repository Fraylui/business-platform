package com.businessplatform;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.businessplatform.identity.MailSender;
import com.jayway.jsonpath.JsonPath;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import jakarta.servlet.http.Cookie;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.sql.SQLException;
import java.util.Base64;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import javax.sql.DataSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** Runs against a real PostgreSQL 18 server, with one control database and one per business. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(PlatformIntegrationTest.DatabaseConfiguration.class)
public abstract class PlatformIntegrationTest {

    protected static final String PASSWORD = "una frase larga y segura";
    protected static final String SESSION_COOKIE = "__Host-session";
    private static final String CSRF_TOKEN = "token-used-by-the-browser";

    protected static final EmbeddedPostgres SERVER = startServer();

    private static final AtomicInteger PHONES = new AtomicInteger(10_000_000);
    private static final BlockingQueue<MailSender.Mail> OUTBOX = new LinkedBlockingQueue<>();

    @Autowired
    protected MockMvc mvc;

    protected record Owner(Cookie session, UUID businessId, String phone) {}

    @DynamicPropertySource
    static void tenancyProperties(DynamicPropertyRegistry registry) {
        registry.add("platform.tenancy.server-url", () -> "jdbc:postgresql://localhost:%d/".formatted(SERVER.getPort()));
        registry.add("platform.tenancy.admin-username", () -> "postgres");
        registry.add("platform.tenancy.admin-password", () -> "");
        registry.add("platform.tenancy.credential-key", () -> Base64.getEncoder().encodeToString(new byte[32]));
        registry.add("platform.identity.two-step-key", () -> Base64.getEncoder().encodeToString(new byte[32]));
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class DatabaseConfiguration {

        @Bean
        DataSource dataSource() {
            return SERVER.getDatabase("postgres", "control");
        }

        @Bean
        @Primary
        MailSender recordingMailSender() {
            return OUTBOX::add;
        }
    }

    /** Waits for the next message to this address, ignoring mail meant for other tests. */
    protected static MailSender.Mail awaitMail(String to) throws InterruptedException {
        var deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (System.nanoTime() < deadline) {
            var mail = OUTBOX.poll(200, TimeUnit.MILLISECONDS);
            if (mail != null && mail.to().equals(to)) {
                return mail;
            }
            if (mail != null) {
                OUTBOX.add(mail);
            }
        }
        throw new AssertionError("No mail arrived for " + to);
    }

    protected static boolean mailArrives(String to) throws InterruptedException {
        try {
            awaitMail(to);
            return true;
        } catch (AssertionError expected) {
            return false;
        }
    }

    protected static final String NEW_PASSWORD = "otra frase larga y segura";

    /** The business's first branch, where a new business sells. */
    protected String branch(Owner owner) throws Exception {
        var branches = mvc.perform(get("/api/v1/businesses/{id}/branches", owner.businessId()).cookie(owner.session()))
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(branches, "$[0].id");
    }

    /** Adds a worker with one of the starting roles at the first branch, signed in with their own password. */
    protected Cookie worker(Owner owner, String template) throws Exception {
        var roles = mvc.perform(get("/api/v1/businesses/{id}/roles", owner.businessId()).cookie(owner.session()))
                .andReturn().getResponse().getContentAsString();
        return workerWithRole(owner, JsonPath.<List<String>>read(roles, "$[?(@.templateCode=='%s')].id".formatted(template)).getFirst());
    }

    /** Adds a worker with the given role at the first branch, signed in with their own password. */
    protected Cookie workerWithRole(Owner owner, String roleId) throws Exception {
        var phone = nextPhone();
        var body = """
                {"firstNames":"Luis Alberto","paternalSurname":"Tineo","maternalSurname":"Cárdenas",
                 "phone":"%s","roleId":"%s","branchIds":["%s"]}
                """.formatted(phone, roleId, branch(owner));
        var added = mvc.perform(signed(post("/api/v1/businesses/{id}/staff", owner.businessId()), owner.session()).content(body))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        var temporary = JsonPath.<String>read(added, "$.temporaryPassword");
        var session = login(phone, temporary);
        mvc.perform(signed(post("/api/v1/auth/password"), session)
                        .content("{\"currentPassword\":\"%s\",\"newPassword\":\"%s\"}".formatted(temporary, NEW_PASSWORD)))
                .andExpect(status().isNoContent());
        return session;
    }

    protected static String nextPhone() {
        return "9" + PHONES.incrementAndGet();
    }

    protected Owner registerBusiness() throws Exception {
        var phone = nextPhone();
        var result = mvc.perform(post("/api/v1/onboarding/businesses")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registration(phone, PASSWORD)))
                .andExpect(status().isCreated())
                .andReturn();
        return ownerFrom(result, phone);
    }

    protected static Owner ownerFrom(MvcResult registration, String phone) throws Exception {
        var businessId = JsonPath.<String>read(registration.getResponse().getContentAsString(), "$.businessId");
        return new Owner(sessionFrom(registration.getResponse().getHeaders("Set-Cookie")), UUID.fromString(businessId), phone);
    }

    protected Cookie login(String phone, String password) throws Exception {
        var result = mvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"phone\":\"%s\",\"password\":\"%s\"}".formatted(phone, password)))
                .andExpect(status().isNoContent())
                .andReturn();
        return sessionFrom(result.getResponse().getHeaders("Set-Cookie"));
    }

    /** Adds the session and CSRF token that a browser would send on a state-changing request. */
    protected static MockHttpServletRequestBuilder signed(MockHttpServletRequestBuilder request, Cookie session) {
        return request
                .cookie(session, new Cookie("XSRF-TOKEN", CSRF_TOKEN))
                .header("X-XSRF-TOKEN", CSRF_TOKEN)
                .contentType(MediaType.APPLICATION_JSON);
    }

    protected static String registration(String phone, String password) {
        return """
                {"tradeName":"Bodega de prueba","districtCode":"050101","categoryCodes":["neighborhood-store","clothing"],
                 "ownerFirstNames":"Ana María","ownerPaternalSurname":"Quispe","ownerMaternalSurname":"Rojas",
                 "phone":"%s","password":"%s"}
                """.formatted(phone, password);
    }

    protected static Cookie sessionFrom(Collection<String> setCookies) {
        var header = setCookies.stream()
                .filter(cookie -> cookie.startsWith(SESSION_COOKIE + "="))
                .findFirst()
                .orElseThrow(() -> new AssertionError("The response did not open a session"));
        return new Cookie(SESSION_COOKIE, header.substring(header.indexOf('=') + 1, header.indexOf(';')));
    }

    private static EmbeddedPostgres startServer() {
        try {
            var server = EmbeddedPostgres.builder().start();
            try (var connection = server.getPostgresDatabase().getConnection();
                    var statement = connection.createStatement()) {
                statement.execute("CREATE DATABASE control");
            }
            return server;
        } catch (IOException exception) {
            throw new UncheckedIOException("Could not start the embedded database", exception);
        } catch (SQLException exception) {
            throw new IllegalStateException("Could not prepare the embedded database", exception);
        }
    }
}
