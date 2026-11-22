package com.businessplatform.apikey;

import com.businessplatform.common.DomainException;
import com.businessplatform.team.AccessContext;
import com.businessplatform.team.AccessScope;
import com.businessplatform.team.Permission;
import java.util.EnumMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Another system, identified by one of a business's API keys, with the scopes that key carries. */
public record ApiClient(UUID keyId, UUID businessId, Set<ApiScope> scopes) {

    public boolean may(ApiScope scope) {
        return scopes.contains(scope);
    }

    public void require(ApiScope scope) {
        if (!may(scope)) {
            throw DomainException.forbidden();
        }
    }

    /**
     * The key as a read-only member of the business: every branch, no owner powers, no limits, and only the
     * permissions its scopes need. Costs stay hidden because no scope grants COST_VIEW.
     */
    public AccessContext asContext() {
        var permissions = new EnumMap<Permission, AccessScope>(Permission.class);
        if (may(ApiScope.SALES_READ)) {
            permissions.put(Permission.REPORT_VIEW, AccessScope.ALL);
        }
        return new AccessContext(keyId, businessId, false, Map.copyOf(permissions), Map.of(), Set.of(), true);
    }
}
