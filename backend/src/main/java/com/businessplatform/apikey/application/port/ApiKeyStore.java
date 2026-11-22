package com.businessplatform.apikey.application.port;

import com.businessplatform.apikey.ApiScope;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

public interface ApiKeyStore {

    record KeyView(UUID id, String name, String prefix, Set<ApiScope> scopes, Instant createdAt, Instant lastUsedAt, Instant revokedAt) {}

    /** What is needed to check a presented key: its hash, its business and whether that business may be reached. */
    record Stored(UUID id, UUID businessId, byte[] secretHash, Set<ApiScope> scopes, boolean revoked, boolean businessActive) {}

    List<KeyView> keys(UUID businessId);

    int activeCount(UUID businessId);

    UUID insert(UUID businessId, String name, String prefix, byte[] secretHash, Set<ApiScope> scopes, UUID createdBy);

    boolean revoke(UUID businessId, UUID keyId);

    Optional<Stored> findByPrefix(String prefix);

    /** Notes the key was used; at most once a minute per key, so reads do not turn into writes. */
    void touch(UUID keyId);
}
