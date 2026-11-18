package com.businessplatform.team.domain;

import com.businessplatform.team.AccessScope;
import com.businessplatform.team.LimitKey;
import com.businessplatform.team.Permission;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** The vocabulary of the team module. */
public final class TeamModels {

    private TeamModels() {}

    public record PermissionGrant(Permission permission, AccessScope scope) {}

    public record RoleView(
            UUID id, String name, String templateCode, boolean owner, List<PermissionGrant> permissions, Map<LimitKey, Long> limits) {}

    public record RoleDefinition(String name, List<PermissionGrant> permissions, Map<LimitKey, Long> limits) {}

    public record BranchView(UUID id, String name, boolean main) {}

    public record AssignmentView(UUID roleId, String roleName, UUID branchId) {}

    public record StaffView(
            UUID personId,
            String firstNames,
            String paternalSurname,
            String maternalSurname,
            String phone,
            String status,
            List<AssignmentView> assignments) {}

    public record NewStaff(
            String firstNames, String paternalSurname, String maternalSurname, String phone, UUID roleId, List<UUID> branchIds) {}

    public record AddedStaff(StaffView staff, String temporaryPassword) {}

    public record Assignment(UUID roleId, UUID branchId, boolean owner) {}
}
