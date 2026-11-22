package com.businessplatform.team.application;

import com.businessplatform.common.DomainException;
import com.businessplatform.identity.AuthenticatedPerson;
import com.businessplatform.team.AccessContext;
import com.businessplatform.team.AccessScope;
import com.businessplatform.team.BusinessAccess;
import com.businessplatform.team.LimitKey;
import com.businessplatform.team.Permission;
import com.businessplatform.team.application.port.TeamStore;
import com.businessplatform.team.domain.TeamModels.Assignment;
import com.businessplatform.team.domain.TeamPolicy;
import com.businessplatform.tenancy.TenancyService;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.UUID;
import org.springframework.stereotype.Service;

@Service
public class AccessUseCases implements BusinessAccess {

    private final TenancyService tenancy;
    private final TeamStore store;

    public AccessUseCases(TenancyService tenancy, TeamStore store) {
        this.tenancy = tenancy;
        this.store = store;
    }

    @Override
    public AccessContext require(AuthenticatedPerson person, UUID businessId, Permission permission) {
        var context = enter(person, businessId);
        if (!context.has(permission)) {
            throw DomainException.forbidden();
        }
        return context;
    }

    @Override
    public AccessContext enter(AuthenticatedPerson person, UUID businessId) {
        if (person.mustChangePassword()) {
            throw new DomainException(
                    DomainException.Kind.FORBIDDEN, "PASSWORD_CHANGE_REQUIRED", "Cambia tu contraseña temporal para continuar.");
        }
        var membership = tenancy.membership(businessId, person.personId());
        if (membership == TenancyService.Membership.NONE) {
            throw DomainException.notFound();
        }
        if (membership == TenancyService.Membership.HELD) {
            throw new DomainException(DomainException.Kind.FORBIDDEN, "BUSINESS_ON_HOLD",
                    "La suscripción de este negocio está suspendida. Tus datos están guardados: se reactiva al registrar el pago.");
        }
        var assignments = store.activeAssignments(businessId, person.personId());
        if (assignments.isEmpty()) {
            throw DomainException.notFound();
        }

        var permissions = new EnumMap<Permission, AccessScope>(Permission.class);
        var limits = new EnumMap<LimitKey, Long>(LimitKey.class);
        var branches = new HashSet<UUID>();
        for (var assignment : assignments) {
            if (assignment.branchId() != null) {
                branches.add(assignment.branchId());
            }
            store.grantsOfRole(businessId, assignment.roleId())
                    .forEach(grant -> permissions.merge(grant.permission(), grant.scope(), TeamPolicy::wider));
            store.limitsOfRole(businessId, assignment.roleId()).forEach((key, value) -> limits.merge(key, value, Math::max));
        }
        var owner = assignments.stream().anyMatch(Assignment::owner);
        var allBranches = assignments.stream().anyMatch(assignment -> assignment.branchId() == null);
        return new AccessContext(person.personId(), businessId, owner, permissions, limits, branches, allBranches);
    }
}
