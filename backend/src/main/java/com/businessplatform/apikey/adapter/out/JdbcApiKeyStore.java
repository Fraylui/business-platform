package com.businessplatform.apikey.adapter.out;

import com.businessplatform.apikey.ApiScope;
import com.businessplatform.apikey.application.port.ApiKeyStore;
import java.sql.Array;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** Keys in the central database, next to the business they belong to. */
@Repository
class JdbcApiKeyStore implements ApiKeyStore {

    private final JdbcTemplate control;

    JdbcApiKeyStore(JdbcTemplate control) {
        this.control = control;
    }

    @Override
    public List<KeyView> keys(UUID businessId) {
        return control.query(
                "SELECT id, name, prefix, scopes, created_at, last_used_at, revoked_at FROM api_key WHERE tenant_id = ? ORDER BY revoked_at NULLS FIRST, created_at DESC",
                (row, index) -> new KeyView(
                        row.getObject("id", UUID.class), row.getString("name"), row.getString("prefix"), scopes(row.getArray("scopes")),
                        instant(row.getTimestamp("created_at")), instant(row.getTimestamp("last_used_at")), instant(row.getTimestamp("revoked_at"))),
                businessId);
    }

    @Override
    public int activeCount(UUID businessId) {
        var total = control.queryForObject("SELECT count(*) FROM api_key WHERE tenant_id = ? AND revoked_at IS NULL", Integer.class, businessId);
        return total == null ? 0 : total;
    }

    @Override
    public UUID insert(UUID businessId, String name, String prefix, byte[] secretHash, Set<ApiScope> scopes, UUID createdBy) {
        return control.queryForObject(
                "INSERT INTO api_key (tenant_id, name, prefix, secret_hash, scopes, created_by) VALUES (?, ?, ?, ?, ?, ?) RETURNING id",
                UUID.class, businessId, name, prefix, secretHash, scopes.stream().map(Enum::name).toArray(String[]::new), createdBy);
    }

    @Override
    public boolean revoke(UUID businessId, UUID keyId) {
        return control.update("UPDATE api_key SET revoked_at = now() WHERE id = ? AND tenant_id = ? AND revoked_at IS NULL", keyId, businessId) == 1;
    }

    @Override
    public Optional<Stored> findByPrefix(String prefix) {
        return control.query(
                        """
                        SELECT k.id, k.tenant_id, k.secret_hash, k.scopes, k.revoked_at IS NOT NULL AS revoked, t.status = 'active' AS active
                        FROM api_key k JOIN tenant t ON t.id = k.tenant_id
                        WHERE k.prefix = ?
                        """,
                        (row, index) -> new Stored(
                                row.getObject("id", UUID.class), row.getObject("tenant_id", UUID.class), row.getBytes("secret_hash"), scopes(row.getArray("scopes")),
                                row.getBoolean("revoked"), row.getBoolean("active")),
                        prefix)
                .stream().findFirst();
    }

    @Override
    public void touch(UUID keyId) {
        control.update("UPDATE api_key SET last_used_at = now() WHERE id = ? AND (last_used_at IS NULL OR last_used_at < now() - interval '1 minute')", keyId);
    }

    private static Set<ApiScope> scopes(Array array) throws SQLException {
        var set = EnumSet.noneOf(ApiScope.class);
        for (var name : (String[]) array.getArray()) {
            set.add(ApiScope.valueOf(name));
        }
        return set;
    }

    private static Instant instant(Timestamp value) {
        return value == null ? null : value.toInstant();
    }
}
