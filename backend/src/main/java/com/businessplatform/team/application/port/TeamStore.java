package com.businessplatform.team.application.port;

import com.businessplatform.identity.PersonProfile;
import com.businessplatform.team.AccessScope;
import com.businessplatform.team.LimitKey;
import com.businessplatform.team.Permission;
import com.businessplatform.team.domain.TeamModels.Assignment;
import com.businessplatform.team.domain.TeamModels.BranchView;
import com.businessplatform.team.domain.TeamModels.PermissionGrant;
import com.businessplatform.team.domain.TeamModels.RoleView;
import com.businessplatform.team.domain.TeamModels.StaffView;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

/** Team data of one business. Every operation names the business it belongs to. */
public interface TeamStore {

    <T> T inTransaction(UUID businessId, Supplier<T> work);

    void lockOwnerChanges(UUID businessId);

    void insertMainBranch(UUID businessId);

    List<BranchView> branches(UUID businessId);

    boolean branchExists(UUID businessId, UUID branchId);

    UUID insertRole(UUID businessId, String templateCode, String name, boolean owner);

    void renameRole(UUID businessId, UUID roleId, String name);

    void deleteRole(UUID businessId, UUID roleId);

    void replaceRoleGrants(UUID businessId, UUID roleId, Map<Permission, AccessScope> permissions, Map<LimitKey, Long> limits);

    List<RoleView> roles(UUID businessId);

    /** Empty when the role does not exist; otherwise, whether it is the owner role. */
    Optional<Boolean> isOwnerRole(UUID businessId, UUID roleId);

    boolean isTemplateRole(UUID businessId, UUID roleId);

    int assignmentsOfRole(UUID businessId, UUID roleId);

    List<PermissionGrant> grantsOfRole(UUID businessId, UUID roleId);

    Map<LimitKey, Long> limitsOfRole(UUID businessId, UUID roleId);

    List<StaffView> staff(UUID businessId);

    boolean hasActiveStaffWithPhone(UUID businessId, String phone);

    boolean isActiveStaff(UUID businessId, UUID personId);

    boolean isOwner(UUID businessId, UUID personId);

    int otherActiveOwners(UUID businessId, UUID personId);

    void saveStaff(UUID businessId, PersonProfile person);

    void revokeStaff(UUID businessId, UUID personId);

    void replaceAssignments(UUID businessId, UUID personId, UUID roleId, List<UUID> branchIds);

    List<Assignment> activeAssignments(UUID businessId, UUID personId);

    void recordEvent(UUID businessId, UUID actorId, String action, String targetType, String targetId);
}
