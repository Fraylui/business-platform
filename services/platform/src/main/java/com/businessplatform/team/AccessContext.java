package com.businessplatform.team;

import com.businessplatform.tenancy.BusinessDatabase;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** What one person may do inside one business, loaded fresh for each request. */
public record AccessContext(
        UUID personId,
        BusinessDatabase database,
        boolean owner,
        Map<Permission, AccessScope> permissions,
        Map<LimitKey, Long> limits,
        Set<UUID> branchIds,
        boolean allBranches) {

    public boolean has(Permission permission) {
        return permissions.containsKey(permission);
    }

    /** Whether the permission reaches a record of this branch created by this person. */
    public boolean allows(Permission permission, UUID branchId, UUID recordOwnerId) {
        var scope = permissions.get(permission);
        if (scope == null) {
            return false;
        }
        return switch (scope) {
            case ALL -> true;
            case BRANCH -> worksIn(branchId);
            case OWN -> worksIn(branchId) && personId.equals(recordOwnerId);
        };
    }

    /** Owners have no limits. Everyone else needs an explicit limit that covers the amount. */
    public boolean withinLimit(LimitKey key, long amount) {
        return owner || amount <= limits.getOrDefault(key, 0L);
    }

    private boolean worksIn(UUID branchId) {
        return allBranches || branchIds.contains(branchId);
    }
}
