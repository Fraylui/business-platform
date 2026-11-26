package com.businessplatform.team.application;

import com.businessplatform.common.DomainException;
import com.businessplatform.common.DomainException.Kind;
import com.businessplatform.identity.AccountRecoveryService;
import com.businessplatform.identity.IdentityService;
import com.businessplatform.identity.PersonProfile;
import com.businessplatform.team.AccessContext;
import com.businessplatform.team.AccessScope;
import com.businessplatform.team.BranchCapacity;
import com.businessplatform.team.BusinessPreparation;
import com.businessplatform.team.Permission;
import com.businessplatform.team.application.port.TeamStore;
import com.businessplatform.team.domain.RoleTemplate;
import com.businessplatform.team.domain.TeamModels.AddedStaff;
import com.businessplatform.team.domain.TeamModels.BranchView;
import com.businessplatform.team.domain.TeamModels.NewStaff;
import com.businessplatform.team.domain.TeamModels.RoleDefinition;
import com.businessplatform.team.domain.TeamModels.RoleView;
import com.businessplatform.team.domain.TeamModels.StaffView;
import com.businessplatform.team.domain.TeamPolicy;
import com.businessplatform.tenancy.TenancyService;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;

@Service
public class TeamUseCases implements BusinessPreparation, BranchCapacity {

    private final TeamStore store;
    private final IdentityService identity;
    private final TenancyService tenancy;
    private final AccountRecoveryService recovery;

    public TeamUseCases(TeamStore store, IdentityService identity, TenancyService tenancy, AccountRecoveryService recovery) {
        this.store = store;
        this.identity = identity;
        this.tenancy = tenancy;
        this.recovery = recovery;
    }

    @Override
    public void prepareBusiness(UUID businessId, PersonProfile owner) {
        store.inTransaction(businessId, () -> {
            store.insertMainBranch(businessId);
            UUID ownerRoleId = null;
            for (var template : RoleTemplate.values()) {
                var isOwner = template == RoleTemplate.OWNER;
                var roleId = store.insertRole(businessId, template.name(), template.displayName(), isOwner);
                store.replaceRoleGrants(businessId, roleId, template.permissions(), template.limits());
                if (isOwner) {
                    ownerRoleId = roleId;
                }
            }
            store.saveStaff(businessId, owner);
            store.replaceAssignments(businessId, owner.id(), ownerRoleId, List.of());
            store.recordEvent(businessId, owner.id(), "business.created", "business", businessId.toString());
            return null;
        });
    }

    public List<BranchView> branches(AccessContext context) {
        return store.branches(context.businessId());
    }

    /** Whoever configures the business adds a branch, up to as many as it has contracted. */
    public BranchView addBranch(AccessContext context, String name) {
        requireConfigure(context);
        var businessId = context.businessId();
        var clean = branchName(name);
        return store.inTransaction(businessId, () -> {
            var allowed = store.lockAllowedBranches(businessId);
            if (store.branchCount(businessId) >= allowed) {
                throw new DomainException(Kind.CONFLICT, "BRANCH_LIMIT",
                        "Tu plan incluye %d %s. Pide más a la plataforma.".formatted(allowed, allowed == 1 ? "sucursal" : "sucursales"));
            }
            if (store.branchNameTaken(businessId, clean, null)) {
                throw branchNameTaken();
            }
            var branch = store.insertBranch(businessId, clean);
            store.recordEvent(businessId, context.personId(), "branch.created", "branch", branch.id().toString());
            return branch;
        });
    }

    /** A branch keeps its history under a new name; branches are never deleted. */
    public void renameBranch(AccessContext context, UUID branchId, String name) {
        requireConfigure(context);
        var businessId = context.businessId();
        var clean = branchName(name);
        store.inTransaction(businessId, () -> {
            if (store.branchNameTaken(businessId, clean, branchId)) {
                throw branchNameTaken();
            }
            if (!store.renameBranch(businessId, branchId, clean)) {
                throw DomainException.notFound();
            }
            return null;
        });
    }

    @Override
    public int allowed(UUID businessId) {
        return store.allowedBranches(businessId);
    }

    @Override
    public int used(UUID businessId) {
        return store.branchCount(businessId);
    }

    @Override
    public void setAllowed(UUID businessId, int branches) {
        store.inTransaction(businessId, () -> {
            store.lockAllowedBranches(businessId);
            if (branches < 1 || branches > MAX_BRANCHES) {
                throw new DomainException(Kind.UNPROCESSABLE, "BRANCHES_RANGE", "Elige de 1 a %d sucursales.".formatted(MAX_BRANCHES));
            }
            if (branches < store.branchCount(businessId)) {
                throw new DomainException(Kind.UNPROCESSABLE, "BRANCHES_IN_USE", "El negocio ya tiene más sucursales que esa cantidad.");
            }
            store.setAllowedBranches(businessId, branches);
            return null;
        });
    }

    private static final int MAX_BRANCHES = 50;
    private static final int MAX_BRANCH_NAME = 60;

    private static String branchName(String name) {
        var clean = name == null ? "" : name.strip().replaceAll("\\s+", " ");
        if (clean.isEmpty() || clean.length() > MAX_BRANCH_NAME) {
            throw new DomainException(Kind.INVALID, "BRANCH_NAME", "Ponle a la sucursal un nombre de hasta %d letras.".formatted(MAX_BRANCH_NAME));
        }
        return clean;
    }

    private static void requireConfigure(AccessContext context) {
        if (!context.owner() && !context.has(Permission.BUSINESS_CONFIGURE)) {
            throw DomainException.forbidden();
        }
    }

    private static DomainException branchNameTaken() {
        return new DomainException(Kind.CONFLICT, "BRANCH_NAME_TAKEN", "Ya tienes una sucursal con ese nombre.");
    }

    public List<RoleView> roles(AccessContext context) {
        return store.roles(context.businessId());
    }

    public UUID createRole(AccessContext context, RoleDefinition definition) {
        TeamPolicy.requireGrantable(context, definition.permissions(), definition.limits());
        var businessId = context.businessId();
        return store.inTransaction(businessId, () -> {
            var roleId = store.insertRole(businessId, null, definition.name().strip(), false);
            store.replaceRoleGrants(businessId, roleId, grantsOf(definition), definition.limits());
            store.recordEvent(businessId, context.personId(), "role.created", "role", roleId.toString());
            return roleId;
        });
    }

    public void updateRole(AccessContext context, UUID roleId, RoleDefinition definition) {
        TeamPolicy.requireGrantable(context, definition.permissions(), definition.limits());
        var businessId = context.businessId();
        store.inTransaction(businessId, () -> {
            requireEditable(businessId, roleId);
            store.renameRole(businessId, roleId, definition.name().strip());
            store.replaceRoleGrants(businessId, roleId, grantsOf(definition), definition.limits());
            store.recordEvent(businessId, context.personId(), "role.updated", "role", roleId.toString());
            return null;
        });
    }

    public void deleteRole(AccessContext context, UUID roleId) {
        var businessId = context.businessId();
        store.inTransaction(businessId, () -> {
            requireEditable(businessId, roleId);
            if (store.isTemplateRole(businessId, roleId)) {
                throw new DomainException(Kind.CONFLICT, "ROLE_PROTECTED", "Los roles iniciales se pueden editar, pero no eliminar.");
            }
            if (store.assignmentsOfRole(businessId, roleId) > 0) {
                throw new DomainException(Kind.CONFLICT, "ROLE_IN_USE", "Hay trabajadores con este rol. Cámbiales el rol primero.");
            }
            store.deleteRole(businessId, roleId);
            store.recordEvent(businessId, context.personId(), "role.deleted", "role", roleId.toString());
            return null;
        });
    }

    public List<StaffView> staff(AccessContext context) {
        return store.staff(context.businessId());
    }

    public AddedStaff addStaff(AccessContext context, NewStaff request) {
        var businessId = context.businessId();
        requireAssignable(context, request.roleId(), request.branchIds());
        if (store.hasActiveStaffWithPhone(businessId, request.phone())) {
            throw new DomainException(Kind.CONFLICT, "STAFF_ALREADY_ACTIVE", "Esa persona ya trabaja en este negocio.");
        }

        var invited = identity.invite(new IdentityService.NewPerson(
                request.firstNames(), request.paternalSurname(), request.maternalSurname(), request.phone()));
        // Uses the names typed by this business, so a phone number never reveals someone's identity.
        var person = new PersonProfile(
                invited.profile().id(),
                request.firstNames().strip(),
                request.paternalSurname().strip(),
                request.maternalSurname().strip(),
                request.phone());
        store.inTransaction(businessId, () -> {
            store.saveStaff(businessId, person);
            store.replaceAssignments(businessId, person.id(), request.roleId(), request.branchIds());
            store.recordEvent(businessId, context.personId(), "staff.added", "person", person.id().toString());
            return null;
        });
        tenancy.addMember(businessId, person.id());
        var staff = store.staff(businessId).stream()
                .filter(member -> member.personId().equals(person.id()))
                .findFirst()
                .orElseThrow(DomainException::notFound);
        return new AddedStaff(staff, invited.temporaryPassword().orElse(null));
    }

    public void changeAssignment(AccessContext context, UUID personId, UUID roleId, List<UUID> branchIds) {
        var businessId = context.businessId();
        requireAssignable(context, roleId, branchIds);
        store.inTransaction(businessId, () -> {
            store.lockOwnerChanges(businessId);
            requireManageable(context, personId);
            if (!store.isOwnerRole(businessId, roleId).orElse(false)) {
                requireAnotherOwner(businessId, personId);
            }
            store.replaceAssignments(businessId, personId, roleId, branchIds);
            store.recordEvent(businessId, context.personId(), "staff.role_changed", "person", personId.toString());
            return null;
        });
    }

    /** Access ends immediately; the person's history stays with the business. */
    public void revokeStaff(AccessContext context, UUID personId) {
        var businessId = context.businessId();
        store.inTransaction(businessId, () -> {
            store.lockOwnerChanges(businessId);
            requireManageable(context, personId);
            requireAnotherOwner(businessId, personId);
            store.revokeStaff(businessId, personId);
            store.recordEvent(businessId, context.personId(), "staff.revoked", "person", personId.toString());
            return null;
        });
        tenancy.revokeMember(businessId, personId);
    }

    /**
     * Lets a business help a worker who lost access. An account that also belongs to another
     * business stays out of reach, so one business can never take over someone's access to another.
     */
    public String resetStaffPassword(AccessContext context, UUID personId) {
        var businessId = context.businessId();
        requireManageable(context, personId);
        if (personId.equals(context.personId()) || store.isOwner(businessId, personId)) {
            throw new DomainException(Kind.CONFLICT, "RESET_NOT_ALLOWED", "Esta cuenta debe recuperarse con su correo o con soporte.");
        }
        if (tenancy.activeBusinessCount(personId) > 1) {
            throw new DomainException(Kind.CONFLICT, "ACCOUNT_SHARED", "Esta persona usa su cuenta en otro negocio. Debe recuperarla con su correo.");
        }
        var temporary = recovery.issueTemporaryPassword(personId);
        store.recordEvent(businessId, context.personId(), "staff.password_reset", "person", personId.toString());
        return temporary;
    }

    private void requireEditable(UUID businessId, UUID roleId) {
        if (store.isOwnerRole(businessId, roleId).orElseThrow(DomainException::notFound)) {
            throw new DomainException(Kind.CONFLICT, "ROLE_PROTECTED", "El rol de dueño no se puede modificar.");
        }
    }

    private void requireAssignable(AccessContext context, UUID roleId, List<UUID> branchIds) {
        var businessId = context.businessId();
        var ownerRole = store.isOwnerRole(businessId, roleId).orElseThrow(DomainException::notFound);
        if (ownerRole && !context.owner()) {
            throw DomainException.forbidden();
        }
        TeamPolicy.requireNoGreaterPower(context, store.grantsOfRole(businessId, roleId), store.limitsOfRole(businessId, roleId));
        for (var branchId : branchIds) {
            if (!store.branchExists(businessId, branchId)) {
                throw DomainException.notFound();
            }
        }
    }

    private void requireManageable(AccessContext context, UUID personId) {
        var businessId = context.businessId();
        if (!store.isActiveStaff(businessId, personId)) {
            throw DomainException.notFound();
        }
        if (!context.owner() && store.isOwner(businessId, personId)) {
            throw DomainException.forbidden();
        }
    }

    private void requireAnotherOwner(UUID businessId, UUID personId) {
        if (store.isOwner(businessId, personId) && store.otherActiveOwners(businessId, personId) == 0) {
            throw new DomainException(Kind.CONFLICT, "LAST_OWNER", "El negocio debe tener al menos un dueño.");
        }
    }

    private static Map<Permission, AccessScope> grantsOf(RoleDefinition definition) {
        var permissions = new EnumMap<Permission, AccessScope>(Permission.class);
        definition.permissions().forEach(grant -> permissions.put(grant.permission(), grant.scope()));
        return permissions;
    }
}
