package com.businessplatform.tenancy;

import com.businessplatform.common.DomainException;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import jakarta.annotation.PreDestroy;
import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.regex.Pattern;
import org.flywaydb.core.Flyway;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/** Creates one isolated database per business and hands out connections to it. */
@Service
public class TenancyService {

    private static final Pattern SAFE_IDENTIFIER = Pattern.compile("^tenant_[0-9a-f]{32}(_app)?$");
    private static final int PASSWORD_BYTES = 32;
    private static final String TENANT_MIGRATIONS = "classpath:db/tenant";
    private static final Logger log = LoggerFactory.getLogger(TenancyService.class);

    public record NewBusiness(String tradeName, String districtCode, List<String> categoryCodes, String otherActivity) {}

    public record BusinessSummary(UUID id, String tradeName, String status) {}

    private record ConnectionDetails(String databaseName, String role, byte[] encryptedPassword) {}

    private final JdbcTemplate control;
    private final TenancyProperties properties;
    private final CredentialCipher cipher;
    private final SecureRandom random = new SecureRandom();
    private final Map<UUID, HikariDataSource> pools;
    private final Map<UUID, Instant> lastUsed = new HashMap<>();
    /** Set while background work runs, so it never counts as someone using the business. */
    private static final ScopedValue<Boolean> BACKGROUND = ScopedValue.newInstance();

    TenancyService(JdbcTemplate control, TenancyProperties properties, CredentialCipher cipher) {
        this.control = control;
        this.properties = properties;
        this.cipher = cipher;
        this.pools = new LinkedHashMap<>(16, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<UUID, HikariDataSource> eldest) {
                var full = size() > properties.openBusinessPools();
                if (full) {
                    eldest.getValue().close();
                    lastUsed.remove(eldest.getKey());
                }
                return full;
            }
        };
    }

    /** Registers the business and links its owner; the database is created afterwards. */
    @Transactional
    public UUID reserve(NewBusiness business, UUID ownerId) {
        var suffix = UUID.randomUUID().toString().replace("-", "");
        var databaseName = "tenant_" + suffix;
        var role = databaseName + "_app";
        var password = newPassword();
        var businessId = control.queryForObject(
                """
                INSERT INTO tenant (trade_name, district_code, other_activity, database_name, database_role, encrypted_password)
                VALUES (?, ?, ?, ?, ?, ?) RETURNING id
                """,
                UUID.class,
                business.tradeName().strip(),
                business.districtCode(),
                business.otherActivity(),
                databaseName,
                role,
                cipher.encrypt(password, databaseName));
        for (var categoryCode : business.categoryCodes().stream().distinct().toList()) {
            control.update("INSERT INTO tenant_category (tenant_id, category_code) VALUES (?, ?)", businessId, categoryCode);
        }
        addMember(businessId, ownerId);
        return businessId;
    }

    /** Creates the database and role, closes access to everyone else and applies the schema. */
    public void provision(UUID businessId) {
        var details = details(businessId);
        var password = cipher.decrypt(details.encryptedPassword(), details.databaseName());
        var database = requireSafe(details.databaseName());
        var role = requireSafe(details.role());
        try (var admin = adminConnection(); var statement = admin.createStatement()) {
            statement.execute("CREATE ROLE \"%s\" LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE PASSWORD '%s'".formatted(role, password));
            statement.execute("GRANT \"%s\" TO CURRENT_USER".formatted(role));
            statement.execute("CREATE DATABASE \"%s\" OWNER \"%s\"".formatted(database, role));
            statement.execute("REVOKE ALL ON DATABASE \"%s\" FROM PUBLIC".formatted(database));
        } catch (SQLException exception) {
            throw new IllegalStateException("Could not create the business database", exception);
        }
        migrate(businessId, TENANT_MIGRATIONS);
    }

    /** Every business in use, for the few daily tasks that must reach all of them. */
    public List<UUID> activeBusinesses() {
        return control.queryForList("SELECT id FROM tenant WHERE status = 'active' ORDER BY id", UUID.class);
    }

    /**
     * Applies pending changes to every active business, several at a time so thousands of databases update in minutes;
     * one failure never blocks the others.
     */
    public int migrateActiveBusinesses() {
        var businesses = control.queryForList("SELECT id FROM tenant WHERE status = 'active'", UUID.class);
        var migrated = 0;
        try (var workers = Executors.newFixedThreadPool(Math.clamp(properties.migrationThreads(), 1, 16))) {
            var results = new ArrayList<Future<?>>();
            for (var businessId : businesses) {
                results.add(workers.submit(() -> migrate(businessId, TENANT_MIGRATIONS)));
            }
            for (var index = 0; index < results.size(); index++) {
                try {
                    results.get(index).get();
                    migrated++;
                } catch (ExecutionException exception) {
                    if (exception.getCause() instanceof Error error) {
                        throw error;
                    }
                    log.error("Could not update the database of business {}", businesses.get(index), exception.getCause());
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    log.error("Updating business databases was interrupted after {} of {} businesses; updates in progress were cancelled", migrated, businesses.size());
                    return migrated;
                }
            }
        }
        return migrated;
    }

    void migrate(UUID businessId, String... locations) {
        var details = details(businessId);
        Flyway.configure()
                .dataSource(
                        properties.serverUrl() + requireSafe(details.databaseName()),
                        requireSafe(details.role()),
                        cipher.decrypt(details.encryptedPassword(), details.databaseName()))
                .locations(locations)
                .load()
                .migrate();
    }

    public int registrationsInTheLastHour() {
        var count = control.queryForObject("SELECT count(*) FROM tenant WHERE created_at > now() - interval '1 hour'", Integer.class);
        return count == null ? 0 : count;
    }

    public void activate(UUID businessId) {
        control.update("UPDATE tenant SET status = 'active' WHERE id = ?", businessId);
    }

    /** Removes every trace of a registration that could not be completed. */
    public void discard(UUID businessId) {
        var details = details(businessId);
        closePool(businessId);
        try (var admin = adminConnection(); var statement = admin.createStatement()) {
            statement.execute("DROP DATABASE IF EXISTS \"%s\" WITH (FORCE)".formatted(requireSafe(details.databaseName())));
            statement.execute("DROP ROLE IF EXISTS \"%s\"".formatted(requireSafe(details.role())));
        } catch (SQLException exception) {
            throw new IllegalStateException("Could not remove the business database", exception);
        }
        control.update("DELETE FROM tenant WHERE id = ?", businessId);
    }

    public BusinessDatabase open(UUID businessId) {
        var pool = pool(businessId);
        return new BusinessDatabase(
                businessId, new JdbcTemplate(pool), new TransactionTemplate(new DataSourceTransactionManager(pool)));
    }

    public void addMember(UUID businessId, UUID personId) {
        control.update(
                """
                INSERT INTO membership (person_id, tenant_id) VALUES (?, ?)
                ON CONFLICT (person_id, tenant_id) DO UPDATE SET status = 'active', revoked_at = NULL
                """,
                personId,
                businessId);
    }

    public void revokeMember(UUID businessId, UUID personId) {
        control.update(
                "UPDATE membership SET status = 'revoked', revoked_at = now() WHERE tenant_id = ? AND person_id = ? AND status = 'active'",
                businessId,
                personId);
    }

    /** Answers only for active members of active businesses. */
    public boolean isActiveMember(UUID businessId, UUID personId) {
        var count = control.queryForObject(
                """
                SELECT count(*) FROM membership m JOIN tenant t ON t.id = m.tenant_id
                WHERE m.tenant_id = ? AND m.person_id = ? AND m.status = 'active' AND t.status = 'active'
                """,
                Integer.class,
                businessId,
                personId);
        return count != null && count > 0;
    }

    public int activeBusinessCount(UUID personId) {
        var count = control.queryForObject(
                "SELECT count(*) FROM membership WHERE person_id = ? AND status = 'active'", Integer.class, personId);
        return count == null ? 0 : count;
    }

    public List<BusinessSummary> businessesOf(UUID personId) {
        return control.query(
                """
                SELECT t.id, t.trade_name, t.status FROM membership m JOIN tenant t ON t.id = m.tenant_id
                WHERE m.person_id = ? AND m.status = 'active' AND t.status = 'active'
                ORDER BY t.trade_name
                """,
                (row, index) -> new BusinessSummary(
                        row.getObject("id", UUID.class), row.getString("trade_name"), row.getString("status")),
                personId);
    }

    /** Keeps a business's data and database but stops its team from working, until {@link #release}. */
    public void hold(UUID businessId, String reason) {
        if (control.update("UPDATE tenant SET held_at = now(), hold_reason = ? WHERE id = ? AND held_at IS NULL", reason, businessId) == 0) {
            requireKnown(businessId);
        }
    }

    public void release(UUID businessId) {
        if (control.update("UPDATE tenant SET held_at = NULL, hold_reason = NULL WHERE id = ? AND held_at IS NOT NULL", businessId) == 0) {
            requireKnown(businessId);
        }
    }

    public enum Membership { NONE, HELD, OPEN }

    /** Membership and hold in one read, for the check made on every request. */
    public Membership membership(UUID businessId, UUID personId) {
        var held = control.query(
                """
                SELECT t.held_at IS NOT NULL AS held FROM membership m JOIN tenant t ON t.id = m.tenant_id
                WHERE m.tenant_id = ? AND m.person_id = ? AND m.status = 'active' AND t.status = 'active'
                """,
                (row, index) -> row.getBoolean("held"), businessId, personId);
        if (held.isEmpty()) {
            return Membership.NONE;
        }
        return held.getFirst() ? Membership.HELD : Membership.OPEN;
    }

    public boolean isHeld(UUID businessId) {
        return Boolean.TRUE.equals(control.queryForObject("SELECT held_at IS NOT NULL FROM tenant WHERE id = ?", Boolean.class, businessId));
    }

    private void requireKnown(UUID businessId) {
        var count = control.queryForObject("SELECT count(*) FROM tenant WHERE id = ?", Integer.class, businessId);
        if (count == null || count == 0) {
            throw DomainException.notFound();
        }
    }

    @PreDestroy
    synchronized void closePools() {
        pools.values().forEach(HikariDataSource::close);
        pools.clear();
        lastUsed.clear();
    }

    /** Releases the connections and maintenance thread of businesses nobody has used for a while. */
    @Scheduled(fixedDelayString = "${platform.tenancy.idle-sweep-every:PT1M}", initialDelayString = "${platform.tenancy.idle-sweep-every:PT1M}")
    void closeIdlePools() {
        var timeout = properties.idlePoolTimeout().compareTo(Duration.ofMinutes(1)) < 0 ? Duration.ofMinutes(1) : properties.idlePoolTimeout();
        var closed = closePoolsUnusedSince(Instant.now().minus(timeout));
        if (closed > 0) {
            log.info("Released the connections of {} idle businesses", closed);
        }
    }

    /** Closes every pool last used before the cutoff that has no connection in use; it reopens on the next request. */
    int closePoolsUnusedSince(Instant cutoff) {
        var idle = new ArrayList<HikariDataSource>();
        synchronized (this) {
            for (var entry = pools.entrySet().iterator(); entry.hasNext(); ) {
                var pool = entry.next();
                var used = lastUsed.get(pool.getKey());
                if (!busy(pool.getValue()) && (used == null || used.isBefore(cutoff))) {
                    idle.add(pool.getValue());
                    entry.remove();
                    lastUsed.remove(pool.getKey());
                }
            }
        }
        idle.forEach(HikariDataSource::close);
        return idle.size();
    }

    private static boolean busy(HikariDataSource pool) {
        var state = pool.getHikariPoolMXBean();
        return state != null && (state.getActiveConnections() > 0 || state.getThreadsAwaitingConnection() > 0);
    }

    synchronized boolean isOpen(UUID businessId) {
        return pools.containsKey(businessId);
    }

    /** The businesses with connections open right now: the ones in use, where background work is worth doing. */
    public synchronized Set<UUID> openBusinesses() {
        return Set.copyOf(pools.keySet());
    }

    /** Notes that a business has work of this kind waiting, so background jobs find it even when nobody uses it. */
    public void notePendingWork(UUID businessId, String kind) {
        control.update("INSERT INTO pending_work (tenant_id, kind) VALUES (?, ?) ON CONFLICT DO NOTHING", businessId, kind);
    }

    public void clearPendingWork(UUID businessId, String kind) {
        control.update("DELETE FROM pending_work WHERE tenant_id = ? AND kind = ?", businessId, kind);
    }

    /** Active businesses with work of this kind waiting, oldest first. */
    public List<UUID> businessesWithPendingWork(String kind) {
        return control.queryForList("""
                SELECT w.tenant_id FROM pending_work w JOIN tenant t ON t.id = w.tenant_id
                WHERE w.kind = ? AND t.status = 'active' ORDER BY w.since LIMIT 500
                """, UUID.class, kind);
    }

    /** Runs work that is not a person using the business, such as sending alerts, so quiet businesses still go idle. */
    public void inBackground(Runnable work) {
        ScopedValue.where(BACKGROUND, true).run(work);
    }

    private synchronized HikariDataSource pool(UUID businessId) {
        var existing = pools.get(businessId);
        if (existing != null) {
            recordUse(businessId);
            return existing;
        }
        var details = details(businessId);
        var config = new HikariConfig();
        config.setJdbcUrl(properties.serverUrl() + requireSafe(details.databaseName()));
        config.setUsername(details.role());
        config.setPassword(cipher.decrypt(details.encryptedPassword(), details.databaseName()));
        config.setMaximumPoolSize(properties.connectionsPerBusiness());
        config.setMinimumIdle(0);
        config.setIdleTimeout(Duration.ofMinutes(2).toMillis());
        config.setConnectionTimeout(Duration.ofSeconds(5).toMillis());
        config.setPoolName("business-" + businessId);
        var pool = new HikariDataSource(config);
        pools.put(businessId, pool);
        recordUse(businessId);
        return pool;
    }

    private void recordUse(UUID businessId) {
        if (!BACKGROUND.isBound()) {
            lastUsed.put(businessId, Instant.now());
        }
    }

    private synchronized void closePool(UUID businessId) {
        var pool = pools.remove(businessId);
        lastUsed.remove(businessId);
        if (pool != null) {
            pool.close();
        }
    }

    private ConnectionDetails details(UUID businessId) {
        return control.query(
                        "SELECT database_name, database_role, encrypted_password FROM tenant WHERE id = ?",
                        (row, index) -> new ConnectionDetails(
                                row.getString("database_name"), row.getString("database_role"), row.getBytes("encrypted_password")),
                        businessId)
                .stream()
                .findFirst()
                .orElseThrow(DomainException::notFound);
    }

    private Connection adminConnection() throws SQLException {
        return DriverManager.getConnection(properties.serverUrl() + "postgres", properties.adminUsername(), properties.adminPassword());
    }

    private String newPassword() {
        var bytes = new byte[PASSWORD_BYTES];
        random.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static String requireSafe(String identifier) {
        if (!SAFE_IDENTIFIER.matcher(identifier).matches()) {
            throw new IllegalStateException("Unsafe database identifier");
        }
        return identifier;
    }
}
