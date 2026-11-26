package com.businessplatform.team.adapter.in;

import com.businessplatform.idempotency.IdempotencyGuard;
import com.businessplatform.identity.AccountRecoveryService;
import com.businessplatform.identity.AuthenticatedPerson;
import com.businessplatform.identity.IdentityService;
import com.businessplatform.identity.PersonProfile;
import com.businessplatform.identity.TwoStepService;
import com.businessplatform.team.AccessScope;
import com.businessplatform.team.BusinessAccess;
import com.businessplatform.team.LimitKey;
import com.businessplatform.team.Permission;
import com.businessplatform.team.application.TeamUseCases;
import com.businessplatform.team.domain.TeamModels.AddedStaff;
import com.businessplatform.team.domain.TeamModels.BranchView;
import com.businessplatform.team.domain.TeamModels.NewStaff;
import com.businessplatform.team.domain.TeamModels.PermissionGrant;
import com.businessplatform.team.domain.TeamModels.RoleDefinition;
import com.businessplatform.team.domain.TeamModels.RoleView;
import com.businessplatform.team.domain.TeamModels.StaffView;
import com.businessplatform.tenancy.TenancyService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
class TeamController {

    private final BusinessAccess access;
    private final TeamUseCases team;
    private final IdentityService identity;
    private final TenancyService tenancy;
    private final AccountRecoveryService recovery;
    private final IdempotencyGuard idempotency;
    private final TwoStepService twoStep;

    TeamController(
            BusinessAccess access,
            TeamUseCases team,
            IdentityService identity,
            TenancyService tenancy,
            AccountRecoveryService recovery,
            IdempotencyGuard idempotency,
            TwoStepService twoStep) {
        this.access = access;
        this.team = team;
        this.identity = identity;
        this.tenancy = tenancy;
        this.recovery = recovery;
        this.idempotency = idempotency;
        this.twoStep = twoStep;
    }

    record Me(
            PersonProfile person,
            String confirmedEmail,
            boolean mustChangePassword,
            boolean twoStepEnabled,
            List<TenancyService.BusinessSummary> businesses) {}

    record MyAccess(
            UUID businessId,
            boolean owner,
            Map<Permission, AccessScope> permissions,
            Map<LimitKey, Long> limits,
            Set<UUID> branchIds,
            boolean allBranches) {}

    record TemporaryPassword(String temporaryPassword) {}

    record GrantRequest(@NotNull Permission permission, @NotNull AccessScope scope) {}

    record RoleRequest(
            @NotBlank @Size(max = 60) String name,
            @NotNull List<@Valid GrantRequest> permissions,
            @NotNull Map<LimitKey, @NotNull @PositiveOrZero Long> limits) {

        RoleDefinition toDefinition() {
            var grants = permissions.stream().map(grant -> new PermissionGrant(grant.permission(), grant.scope())).toList();
            return new RoleDefinition(name, grants, limits);
        }
    }

    record StaffRequest(
            @NotBlank @Size(max = 80) String firstNames,
            @NotBlank @Size(max = 60) String paternalSurname,
            @NotBlank @Size(max = 60) String maternalSurname,
            @NotBlank @Pattern(regexp = "^9[0-9]{8}$") String phone,
            @NotNull UUID roleId,
            @NotNull List<@NotNull UUID> branchIds) {}

    record AssignmentRequest(@NotNull UUID roleId, @NotNull List<@NotNull UUID> branchIds) {}

    record CreatedRole(UUID id) {}

    @GetMapping("/me")
    Me me(@AuthenticationPrincipal AuthenticatedPerson person) {
        return new Me(
                identity.profile(person.personId()),
                recovery.confirmedEmail(person.personId()).orElse(null),
                person.mustChangePassword(),
                twoStep.isActive(person.personId()),
                tenancy.businessesOf(person.personId()));
    }

    @GetMapping("/businesses/{businessId}/access")
    MyAccess myAccess(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId) {
        var context = access.enter(person, businessId);
        return new MyAccess(businessId, context.owner(), context.permissions(), context.limits(), context.branchIds(), context.allBranches());
    }

    @GetMapping("/businesses/{businessId}/branches")
    List<BranchView> branches(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId) {
        return team.branches(access.enter(person, businessId));
    }

    record BranchRequest(@NotBlank @Size(max = 60) String name) {}

    @PostMapping("/businesses/{businessId}/branches")
    @ResponseStatus(HttpStatus.CREATED)
    BranchView addBranch(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @Valid @RequestBody BranchRequest request) {
        return team.addBranch(access.enter(person, businessId), request.name());
    }

    @PutMapping("/businesses/{businessId}/branches/{branchId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void renameBranch(
            @AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @PathVariable UUID branchId, @Valid @RequestBody BranchRequest request) {
        team.renameBranch(access.enter(person, businessId), branchId, request.name());
    }

    @GetMapping("/businesses/{businessId}/roles")
    List<RoleView> roles(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId) {
        return team.roles(access.require(person, businessId, Permission.STAFF_MANAGE));
    }

    @PostMapping("/businesses/{businessId}/roles")
    @ResponseStatus(HttpStatus.CREATED)
    CreatedRole createRole(
            @AuthenticationPrincipal AuthenticatedPerson person,
            @PathVariable UUID businessId,
            @RequestHeader(name = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody RoleRequest request) {
        var context = access.require(person, businessId, Permission.STAFF_MANAGE);
        return idempotency.run(
                businessId,
                person.personId(),
                idempotencyKey,
                "team.create-role",
                request,
                CreatedRole.class,
                () -> new CreatedRole(team.createRole(context, request.toDefinition())));
    }

    @PutMapping("/businesses/{businessId}/roles/{roleId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void updateRole(
            @AuthenticationPrincipal AuthenticatedPerson person,
            @PathVariable UUID businessId,
            @PathVariable UUID roleId,
            @Valid @RequestBody RoleRequest request) {
        team.updateRole(access.require(person, businessId, Permission.STAFF_MANAGE), roleId, request.toDefinition());
    }

    @DeleteMapping("/businesses/{businessId}/roles/{roleId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteRole(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @PathVariable UUID roleId) {
        team.deleteRole(access.require(person, businessId, Permission.STAFF_MANAGE), roleId);
    }

    @GetMapping("/businesses/{businessId}/staff")
    List<StaffView> staff(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId) {
        return team.staff(access.require(person, businessId, Permission.STAFF_MANAGE));
    }

    @PostMapping("/businesses/{businessId}/staff")
    @ResponseStatus(HttpStatus.CREATED)
    AddedStaff addStaff(
            @AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @Valid @RequestBody StaffRequest request) {
        return team.addStaff(
                access.require(person, businessId, Permission.STAFF_MANAGE),
                new NewStaff(
                        request.firstNames(),
                        request.paternalSurname(),
                        request.maternalSurname(),
                        request.phone(),
                        request.roleId(),
                        request.branchIds()));
    }

    @PutMapping("/businesses/{businessId}/staff/{personId}/assignment")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void changeAssignment(
            @AuthenticationPrincipal AuthenticatedPerson person,
            @PathVariable UUID businessId,
            @PathVariable UUID personId,
            @Valid @RequestBody AssignmentRequest request) {
        team.changeAssignment(access.require(person, businessId, Permission.STAFF_MANAGE), personId, request.roleId(), request.branchIds());
    }

    @PostMapping("/businesses/{businessId}/staff/{personId}/temporary-password")
    TemporaryPassword resetPassword(
            @AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @PathVariable UUID personId) {
        return new TemporaryPassword(team.resetStaffPassword(access.require(person, businessId, Permission.STAFF_MANAGE), personId));
    }

    @DeleteMapping("/businesses/{businessId}/staff/{personId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void revokeStaff(@AuthenticationPrincipal AuthenticatedPerson person, @PathVariable UUID businessId, @PathVariable UUID personId) {
        team.revokeStaff(access.require(person, businessId, Permission.STAFF_MANAGE), personId);
    }
}
