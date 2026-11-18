package com.businessplatform.team;

import com.businessplatform.common.ApiException;
import com.businessplatform.identity.AuthenticatedPerson;
import com.businessplatform.tenancy.TenancyService;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/** The single place that decides who can enter a business and what they can do there. */
@Service
public class BusinessAccess {

    private final TenancyService tenancy;

    BusinessAccess(TenancyService tenancy) {
        this.tenancy = tenancy;
    }

    public AccessContext require(AuthenticatedPerson person, UUID businessId, Permission permission) {
        var context = enter(person, businessId);
        if (!context.has(permission)) {
            throw ApiException.forbidden();
        }
        return context;
    }

    /** A business the person does not belong to looks exactly like one that does not exist. */
    public AccessContext enter(AuthenticatedPerson person, UUID businessId) {
        if (person.mustChangePassword()) {
            throw new ApiException(HttpStatus.FORBIDDEN, "PASSWORD_CHANGE_REQUIRED", "Cambia tu contraseña temporal para continuar.");
        }
        if (!tenancy.isActiveMember(businessId, person.personId())) {
            throw ApiException.notFound();
        }
        var database = tenancy.open(businessId);
        var assignments = database.jdbc().query(
                """
                SELECT a.role_id, a.branch_id, r.is_owner
                FROM staff_assignment a
                JOIN staff_member s ON s.person_id = a.person_id AND s.status = 'active'
                JOIN role r ON r.id = a.role_id
                WHERE a.person_id = ?
                """,
                (row, index) -> new Assignment(
                        row.getObject("role_id", UUID.class),
                        row.getObject("branch_id", UUID.class),
                        row.getBoolean("is_owner")),
                person.personId());
        if (assignments.isEmpty()) {
            throw ApiException.notFound();
        }

        var permissions = new EnumMap<Permission, AccessScope>(Permission.class);
        var limits = new EnumMap<LimitKey, Long>(LimitKey.class);
        var branches = new HashSet<UUID>();
        for (var assignment : assignments) {
            if (assignment.branchId() != null) {
                branches.add(assignment.branchId());
            }
            database.jdbc().query(
                    "SELECT permission, scope FROM role_permission WHERE role_id = ?",
                    row -> {
                        var scope = AccessScope.valueOf(row.getString("scope"));
                        permissions.merge(Permission.valueOf(row.getString("permission")), scope, BusinessAccess::wider);
                    },
                    assignment.roleId());
            database.jdbc().query(
                    "SELECT limit_key, limit_value FROM role_limit WHERE role_id = ?",
                    row -> {
                        limits.merge(LimitKey.valueOf(row.getString("limit_key")), row.getLong("limit_value"), Math::max);
                    },
                    assignment.roleId());
        }
        var owner = assignments.stream().anyMatch(Assignment::owner);
        var allBranches = assignments.stream().anyMatch(assignment -> assignment.branchId() == null);
        return new AccessContext(person.personId(), database, owner, permissions, limits, branches, allBranches);
    }

    private static AccessScope wider(AccessScope first, AccessScope second) {
        return first.ordinal() <= second.ordinal() ? first : second;
    }

    private record Assignment(UUID roleId, UUID branchId, boolean owner) {}
}
