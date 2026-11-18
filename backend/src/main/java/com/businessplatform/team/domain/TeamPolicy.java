package com.businessplatform.team.domain;

import com.businessplatform.common.DomainException;
import com.businessplatform.team.AccessContext;
import com.businessplatform.team.AccessScope;
import com.businessplatform.team.LimitKey;
import com.businessplatform.team.Permission;
import com.businessplatform.team.domain.TeamModels.PermissionGrant;
import java.util.List;
import java.util.Map;

/** Rules that keep anyone from gaining or handing out more power than they hold. */
public final class TeamPolicy {

    private TeamPolicy() {}

    /** Billing always stays with the owner, and nobody grants what they do not have. */
    public static void requireGrantable(AccessContext actor, List<PermissionGrant> grants, Map<LimitKey, Long> limits) {
        for (var grant : grants) {
            if (grant.permission() == Permission.SUBSCRIPTION_MANAGE) {
                throw DomainException.forbidden();
            }
        }
        requireNoGreaterPower(actor, grants, limits);
    }

    public static void requireNoGreaterPower(AccessContext actor, List<PermissionGrant> grants, Map<LimitKey, Long> limits) {
        if (actor.owner()) {
            return;
        }
        for (var grant : grants) {
            if (!actor.has(grant.permission())) {
                throw DomainException.forbidden();
            }
        }
        limits.forEach((key, value) -> {
            if (!actor.withinLimit(key, value)) {
                throw DomainException.forbidden();
            }
        });
    }

    public static AccessScope wider(AccessScope first, AccessScope second) {
        return first.ordinal() <= second.ordinal() ? first : second;
    }
}
