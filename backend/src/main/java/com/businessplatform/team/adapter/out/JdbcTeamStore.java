package com.businessplatform.team.adapter.out;

import com.businessplatform.audit.AuditLog;
import com.businessplatform.common.DomainException;
import com.businessplatform.identity.PersonProfile;
import com.businessplatform.team.AccessScope;
import com.businessplatform.team.LimitKey;
import com.businessplatform.team.Permission;
import com.businessplatform.team.application.port.TeamStore;
import com.businessplatform.team.domain.TeamModels.Assignment;
import com.businessplatform.team.domain.TeamModels.AssignmentView;
import com.businessplatform.team.domain.TeamModels.BranchView;
import com.businessplatform.team.domain.TeamModels.PermissionGrant;
import com.businessplatform.team.domain.TeamModels.RoleView;
import com.businessplatform.team.domain.TeamModels.StaffView;
import com.businessplatform.tenancy.TenancyService;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class JdbcTeamStore implements TeamStore {

    /** Serializes changes that could leave a business without an owner. */
    private static final long OWNER_CHANGE_LOCK = 7_301L;

    private final TenancyService tenancy;
    private final AuditLog audit;

    JdbcTeamStore(TenancyService tenancy, AuditLog audit) {
        this.tenancy = tenancy;
        this.audit = audit;
    }

    private JdbcTemplate jdbc(UUID businessId) {
        return tenancy.open(businessId).jdbc();
    }

    @Override
    public <T> T inTransaction(UUID businessId, Supplier<T> work) {
        return tenancy.open(businessId).transaction().execute(status -> work.get());
    }

    @Override
    public void lockOwnerChanges(UUID businessId) {
        jdbc(businessId).query("SELECT pg_advisory_xact_lock(?)", row -> {}, OWNER_CHANGE_LOCK);
    }

    @Override
    public void insertMainBranch(UUID businessId) {
        jdbc(businessId).update("INSERT INTO branch (name, is_main) VALUES ('Principal', true)");
    }

    @Override
    public boolean branchNameTaken(UUID businessId, String name, UUID exceptId) {
        return positive(jdbc(businessId).queryForObject(
                "SELECT count(*) FROM branch WHERE lower(name) = lower(?) AND (?::uuid IS NULL OR id <> ?::uuid)", Integer.class, name, exceptId, exceptId));
    }

    @Override
    public BranchView insertBranch(UUID businessId, String name) {
        return jdbc(businessId).queryForObject(
                "INSERT INTO branch (name) VALUES (?) RETURNING id, name, is_main",
                (row, index) -> new BranchView(row.getObject("id", UUID.class), row.getString("name"), row.getBoolean("is_main")), name);
    }

    @Override
    public boolean renameBranch(UUID businessId, UUID branchId, String name) {
        return jdbc(businessId).update("UPDATE branch SET name = ? WHERE id = ?", name, branchId) == 1;
    }

    @Override
    public int branchCount(UUID businessId) {
        var count = jdbc(businessId).queryForObject("SELECT count(*) FROM branch", Integer.class);
        return count == null ? 0 : count;
    }

    @Override
    public int lockAllowedBranches(UUID businessId) {
        var allowed = jdbc(businessId).queryForObject("SELECT branches FROM business_capacity FOR UPDATE", Integer.class);
        return allowed == null ? 1 : allowed;
    }

    @Override
    public int allowedBranches(UUID businessId) {
        var allowed = jdbc(businessId).queryForObject("SELECT branches FROM business_capacity", Integer.class);
        return allowed == null ? 1 : allowed;
    }

    @Override
    public void setAllowedBranches(UUID businessId, int branches) {
        jdbc(businessId).update("UPDATE business_capacity SET branches = ?", branches);
    }

    @Override
    public List<BranchView> branches(UUID businessId) {
        return jdbc(businessId).query(
                "SELECT id, name, is_main FROM branch ORDER BY is_main DESC, name",
                (row, index) -> new BranchView(row.getObject("id", UUID.class), row.getString("name"), row.getBoolean("is_main")));
    }

    @Override
    public boolean branchExists(UUID businessId, UUID branchId) {
        return positive(jdbc(businessId).queryForObject("SELECT count(*) FROM branch WHERE id = ?", Integer.class, branchId));
    }

    @Override
    public UUID insertRole(UUID businessId, String templateCode, String name, boolean owner) {
        try {
            return jdbc(businessId).queryForObject(
                    "INSERT INTO role (template_code, name, is_owner) VALUES (?, ?, ?) RETURNING id", UUID.class, templateCode, name, owner);
        } catch (DuplicateKeyException exception) {
            throw duplicateRoleName();
        }
    }

    @Override
    public void renameRole(UUID businessId, UUID roleId, String name) {
        try {
            jdbc(businessId).update("UPDATE role SET name = ?, updated_at = now() WHERE id = ?", name, roleId);
        } catch (DuplicateKeyException exception) {
            throw duplicateRoleName();
        }
    }

    @Override
    public void deleteRole(UUID businessId, UUID roleId) {
        jdbc(businessId).update("DELETE FROM role WHERE id = ?", roleId);
    }

    @Override
    public void replaceRoleGrants(UUID businessId, UUID roleId, Map<Permission, AccessScope> permissions, Map<LimitKey, Long> limits) {
        var jdbc = jdbc(businessId);
        jdbc.update("DELETE FROM role_permission WHERE role_id = ?", roleId);
        jdbc.update("DELETE FROM role_limit WHERE role_id = ?", roleId);
        permissions.forEach((permission, scope) -> jdbc.update(
                "INSERT INTO role_permission (role_id, permission, scope) VALUES (?, ?, ?)", roleId, permission.name(), scope.name()));
        limits.forEach((key, value) -> jdbc.update(
                "INSERT INTO role_limit (role_id, limit_key, limit_value) VALUES (?, ?, ?)", roleId, key.name(), value));
    }

    @Override
    public List<RoleView> roles(UUID businessId) {
        var jdbc = jdbc(businessId);
        var permissions = new HashMap<UUID, List<PermissionGrant>>();
        jdbc.query("SELECT role_id, permission, scope FROM role_permission ORDER BY permission", row -> {
            permissions.computeIfAbsent(row.getObject("role_id", UUID.class), id -> new ArrayList<>()).add(new PermissionGrant(
                    Permission.valueOf(row.getString("permission")), AccessScope.valueOf(row.getString("scope"))));
        });
        var limits = new HashMap<UUID, Map<LimitKey, Long>>();
        jdbc.query("SELECT role_id, limit_key, limit_value FROM role_limit", row -> {
            limits.computeIfAbsent(row.getObject("role_id", UUID.class), id -> new EnumMap<>(LimitKey.class))
                    .put(LimitKey.valueOf(row.getString("limit_key")), row.getLong("limit_value"));
        });
        return jdbc.query(
                "SELECT id, name, template_code, is_owner FROM role ORDER BY is_owner DESC, name",
                (row, index) -> {
                    var roleId = row.getObject("id", UUID.class);
                    return new RoleView(
                            roleId,
                            row.getString("name"),
                            row.getString("template_code"),
                            row.getBoolean("is_owner"),
                            permissions.getOrDefault(roleId, List.of()),
                            limits.getOrDefault(roleId, Map.of()));
                });
    }

    @Override
    public Optional<Boolean> isOwnerRole(UUID businessId, UUID roleId) {
        return jdbc(businessId).queryForList("SELECT is_owner FROM role WHERE id = ?", Boolean.class, roleId).stream().findFirst();
    }

    @Override
    public boolean isTemplateRole(UUID businessId, UUID roleId) {
        return Boolean.TRUE.equals(jdbc(businessId).queryForObject("SELECT template_code IS NOT NULL FROM role WHERE id = ?", Boolean.class, roleId));
    }

    @Override
    public int assignmentsOfRole(UUID businessId, UUID roleId) {
        return count(jdbc(businessId).queryForObject("SELECT count(*) FROM staff_assignment WHERE role_id = ?", Integer.class, roleId));
    }

    @Override
    public List<PermissionGrant> grantsOfRole(UUID businessId, UUID roleId) {
        return jdbc(businessId).query(
                "SELECT permission, scope FROM role_permission WHERE role_id = ? ORDER BY permission",
                (row, index) -> new PermissionGrant(Permission.valueOf(row.getString("permission")), AccessScope.valueOf(row.getString("scope"))),
                roleId);
    }

    @Override
    public Map<LimitKey, Long> limitsOfRole(UUID businessId, UUID roleId) {
        var limits = new EnumMap<LimitKey, Long>(LimitKey.class);
        jdbc(businessId).query(
                "SELECT limit_key, limit_value FROM role_limit WHERE role_id = ?",
                row -> {
                    limits.put(LimitKey.valueOf(row.getString("limit_key")), row.getLong("limit_value"));
                },
                roleId);
        return limits;
    }

    @Override
    public List<StaffView> staff(UUID businessId) {
        var jdbc = jdbc(businessId);
        var assignments = new HashMap<UUID, List<AssignmentView>>();
        jdbc.query(
                "SELECT a.person_id, a.role_id, r.name, a.branch_id FROM staff_assignment a JOIN role r ON r.id = a.role_id",
                row -> {
                    assignments.computeIfAbsent(row.getObject("person_id", UUID.class), id -> new ArrayList<>()).add(new AssignmentView(
                            row.getObject("role_id", UUID.class), row.getString("name"), row.getObject("branch_id", UUID.class)));
                });
        return jdbc.query(
                "SELECT * FROM staff_member ORDER BY status, paternal_surname, first_names",
                (row, index) -> {
                    var personId = row.getObject("person_id", UUID.class);
                    return new StaffView(
                            personId,
                            row.getString("first_names"),
                            row.getString("paternal_surname"),
                            row.getString("maternal_surname"),
                            row.getString("phone"),
                            row.getString("status"),
                            assignments.getOrDefault(personId, List.of()));
                });
    }

    @Override
    public boolean hasActiveStaffWithPhone(UUID businessId, String phone) {
        return positive(jdbc(businessId).queryForObject(
                "SELECT count(*) FROM staff_member WHERE phone = ? AND status = 'active'", Integer.class, phone));
    }

    @Override
    public boolean isActiveStaff(UUID businessId, UUID personId) {
        return positive(jdbc(businessId).queryForObject(
                "SELECT count(*) FROM staff_member WHERE person_id = ? AND status = 'active'", Integer.class, personId));
    }

    @Override
    public boolean isOwner(UUID businessId, UUID personId) {
        return positive(jdbc(businessId).queryForObject(
                "SELECT count(*) FROM staff_assignment a JOIN role r ON r.id = a.role_id AND r.is_owner WHERE a.person_id = ?",
                Integer.class,
                personId));
    }

    @Override
    public int otherActiveOwners(UUID businessId, UUID personId) {
        return count(jdbc(businessId).queryForObject(
                """
                SELECT count(DISTINCT s.person_id)
                FROM staff_member s
                JOIN staff_assignment a ON a.person_id = s.person_id
                JOIN role r ON r.id = a.role_id AND r.is_owner
                WHERE s.status = 'active' AND s.person_id <> ?
                """,
                Integer.class,
                personId));
    }

    @Override
    public void saveStaff(UUID businessId, PersonProfile person) {
        jdbc(businessId).update(
                """
                INSERT INTO staff_member (person_id, first_names, paternal_surname, maternal_surname, phone)
                VALUES (?, ?, ?, ?, ?)
                ON CONFLICT (person_id) DO UPDATE SET status = 'active', revoked_at = NULL
                """,
                person.id(),
                person.firstNames(),
                person.paternalSurname(),
                person.maternalSurname(),
                person.phone());
    }

    @Override
    public void revokeStaff(UUID businessId, UUID personId) {
        jdbc(businessId).update("UPDATE staff_member SET status = 'revoked', revoked_at = now() WHERE person_id = ?", personId);
    }

    @Override
    public void replaceAssignments(UUID businessId, UUID personId, UUID roleId, List<UUID> branchIds) {
        var jdbc = jdbc(businessId);
        jdbc.update("DELETE FROM staff_assignment WHERE person_id = ?", personId);
        if (branchIds.isEmpty()) {
            jdbc.update("INSERT INTO staff_assignment (person_id, role_id) VALUES (?, ?)", personId, roleId);
            return;
        }
        branchIds.stream().distinct().forEach(branchId -> jdbc.update(
                "INSERT INTO staff_assignment (person_id, role_id, branch_id) VALUES (?, ?, ?)", personId, roleId, branchId));
    }

    @Override
    public List<Assignment> activeAssignments(UUID businessId, UUID personId) {
        return jdbc(businessId).query(
                """
                SELECT a.role_id, a.branch_id, r.is_owner
                FROM staff_assignment a
                JOIN staff_member s ON s.person_id = a.person_id AND s.status = 'active'
                JOIN role r ON r.id = a.role_id
                WHERE a.person_id = ?
                """,
                (row, index) -> new Assignment(
                        row.getObject("role_id", UUID.class), row.getObject("branch_id", UUID.class), row.getBoolean("is_owner")),
                personId);
    }

    @Override
    public void recordEvent(UUID businessId, UUID actorId, String action, String targetType, String targetId) {
        audit.recordByUser(jdbc(businessId), actorId, action, targetType, targetId);
    }

    private static boolean positive(Integer count) {
        return count != null && count > 0;
    }

    private static int count(Integer count) {
        return count == null ? 0 : count;
    }

    private static DomainException duplicateRoleName() {
        return new DomainException(DomainException.Kind.CONFLICT, "ROLE_NAME_TAKEN", "Ya existe un rol con ese nombre.");
    }
}
