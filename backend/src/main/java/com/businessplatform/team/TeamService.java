package com.businessplatform.team;

import com.businessplatform.audit.AuditLog;
import com.businessplatform.common.ApiException;
import com.businessplatform.identity.AccountRecoveryService;
import com.businessplatform.identity.IdentityService;
import com.businessplatform.identity.PersonProfile;
import com.businessplatform.tenancy.BusinessDatabase;
import com.businessplatform.tenancy.TenancyService;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

@Service
public class TeamService {

    /** Serializes changes that could leave a business without an owner. */
    private static final long OWNER_CHANGE_LOCK = 7_301L;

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

    private final IdentityService identity;
    private final TenancyService tenancy;
    private final AuditLog audit;
    private final AccountRecoveryService recovery;

    TeamService(IdentityService identity, TenancyService tenancy, AuditLog audit, AccountRecoveryService recovery) {
        this.identity = identity;
        this.tenancy = tenancy;
        this.audit = audit;
        this.recovery = recovery;
    }

    /** Prepares a new business: main branch, starting roles and its owner. */
    public void prepareBusiness(BusinessDatabase database, PersonProfile owner) {
        database.transaction().executeWithoutResult(status -> {
            var jdbc = database.jdbc();
            jdbc.update("INSERT INTO branch (name, is_main) VALUES ('Principal', true)");
            UUID ownerRoleId = null;
            for (var template : RoleTemplate.values()) {
                var roleId = jdbc.queryForObject(
                        "INSERT INTO role (template_code, name, is_owner) VALUES (?, ?, ?) RETURNING id",
                        UUID.class,
                        template.name(),
                        template.displayName(),
                        template == RoleTemplate.OWNER);
                writePermissions(jdbc, roleId, template.permissions(), template.limits());
                if (template == RoleTemplate.OWNER) {
                    ownerRoleId = roleId;
                }
            }
            insertStaff(jdbc, owner);
            jdbc.update("INSERT INTO staff_assignment (person_id, role_id) VALUES (?, ?)", owner.id(), ownerRoleId);
            audit.recordByUser(jdbc, owner.id(), "business.created", "business", database.businessId().toString());
        });
    }

    public List<BranchView> branches(AccessContext context) {
        return context.database().jdbc().query(
                "SELECT id, name, is_main FROM branch ORDER BY is_main DESC, name",
                (row, index) -> new BranchView(row.getObject("id", UUID.class), row.getString("name"), row.getBoolean("is_main")));
    }

    public List<RoleView> roles(AccessContext context) {
        var jdbc = context.database().jdbc();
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

    public UUID createRole(AccessContext context, RoleDefinition definition) {
        requireGrantable(context, definition);
        return context.database().transaction().execute(status -> {
            var jdbc = context.database().jdbc();
            try {
                var roleId = jdbc.queryForObject("INSERT INTO role (name) VALUES (?) RETURNING id", UUID.class, definition.name().strip());
                writePermissions(jdbc, roleId, asMap(definition), definition.limits());
                audit.recordByUser(jdbc, context.personId(), "role.created", "role", roleId.toString());
                return roleId;
            } catch (DuplicateKeyException exception) {
                throw duplicateRoleName();
            }
        });
    }

    public void updateRole(AccessContext context, UUID roleId, RoleDefinition definition) {
        requireGrantable(context, definition);
        context.database().transaction().executeWithoutResult(status -> {
            var jdbc = context.database().jdbc();
            requireEditable(jdbc, roleId);
            try {
                jdbc.update("UPDATE role SET name = ?, updated_at = now() WHERE id = ?", definition.name().strip(), roleId);
            } catch (DuplicateKeyException exception) {
                throw duplicateRoleName();
            }
            jdbc.update("DELETE FROM role_permission WHERE role_id = ?", roleId);
            jdbc.update("DELETE FROM role_limit WHERE role_id = ?", roleId);
            writePermissions(jdbc, roleId, asMap(definition), definition.limits());
            audit.recordByUser(jdbc, context.personId(), "role.updated", "role", roleId.toString());
        });
    }

    public void deleteRole(AccessContext context, UUID roleId) {
        context.database().transaction().executeWithoutResult(status -> {
            var jdbc = context.database().jdbc();
            requireEditable(jdbc, roleId);
            var template = jdbc.queryForObject("SELECT template_code IS NOT NULL FROM role WHERE id = ?", Boolean.class, roleId);
            if (Boolean.TRUE.equals(template)) {
                throw new ApiException(HttpStatus.CONFLICT, "ROLE_PROTECTED", "Los roles iniciales se pueden editar, pero no eliminar.");
            }
            var inUse = jdbc.queryForObject("SELECT count(*) FROM staff_assignment WHERE role_id = ?", Integer.class, roleId);
            if (inUse != null && inUse > 0) {
                throw new ApiException(HttpStatus.CONFLICT, "ROLE_IN_USE", "Hay trabajadores con este rol. Cámbiales el rol primero.");
            }
            jdbc.update("DELETE FROM role WHERE id = ?", roleId);
            audit.recordByUser(jdbc, context.personId(), "role.deleted", "role", roleId.toString());
        });
    }

    public List<StaffView> staff(AccessContext context) {
        var jdbc = context.database().jdbc();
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

    public AddedStaff addStaff(AccessContext context, NewStaff request) {
        var jdbc = context.database().jdbc();
        requireAssignable(context, request.roleId(), request.branchIds());
        var active = jdbc.queryForObject(
                "SELECT count(*) FROM staff_member WHERE phone = ? AND status = 'active'", Integer.class, request.phone());
        if (active != null && active > 0) {
            throw new ApiException(HttpStatus.CONFLICT, "STAFF_ALREADY_ACTIVE", "Esa persona ya trabaja en este negocio.");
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
        context.database().transaction().executeWithoutResult(status -> {
            insertStaff(jdbc, person);
            replaceAssignments(jdbc, person.id(), request.roleId(), request.branchIds());
            audit.recordByUser(jdbc, context.personId(), "staff.added", "person", person.id().toString());
        });
        tenancy.addMember(context.database().businessId(), person.id());
        return new AddedStaff(findStaff(context, person.id()), invited.temporaryPassword().orElse(null));
    }

    public void changeAssignment(AccessContext context, UUID personId, UUID roleId, List<UUID> branchIds) {
        requireAssignable(context, roleId, branchIds);
        context.database().transaction().executeWithoutResult(status -> {
            var jdbc = context.database().jdbc();
            lockOwnerChanges(jdbc);
            requireManageable(context, personId);
            if (!isOwnerRole(jdbc, roleId)) {
                requireAnotherOwner(jdbc, personId);
            }
            replaceAssignments(jdbc, personId, roleId, branchIds);
            audit.recordByUser(jdbc, context.personId(), "staff.role_changed", "person", personId.toString());
        });
    }

    /** Access ends immediately; the person's history stays with the business. */
    public void revokeStaff(AccessContext context, UUID personId) {
        context.database().transaction().executeWithoutResult(status -> {
            var jdbc = context.database().jdbc();
            lockOwnerChanges(jdbc);
            requireManageable(context, personId);
            requireAnotherOwner(jdbc, personId);
            jdbc.update("UPDATE staff_member SET status = 'revoked', revoked_at = now() WHERE person_id = ?", personId);
            audit.recordByUser(jdbc, context.personId(), "staff.revoked", "person", personId.toString());
        });
        tenancy.revokeMember(context.database().businessId(), personId);
    }

    /**
     * Lets a business help a worker who lost access. An account that also belongs to another
     * business stays out of reach, so one business can never take over someone's access to another.
     */
    public String resetStaffPassword(AccessContext context, UUID personId) {
        var jdbc = context.database().jdbc();
        requireManageable(context, personId);
        if (personId.equals(context.personId()) || isOwner(jdbc, personId)) {
            throw new ApiException(HttpStatus.CONFLICT, "RESET_NOT_ALLOWED", "Esta cuenta debe recuperarse con su correo o con soporte.");
        }
        if (tenancy.activeBusinessCount(personId) > 1) {
            throw new ApiException(HttpStatus.CONFLICT, "ACCOUNT_SHARED", "Esta persona usa su cuenta en otro negocio. Debe recuperarla con su correo.");
        }
        var temporary = recovery.issueTemporaryPassword(personId);
        audit.recordByUser(jdbc, context.personId(), "staff.password_reset", "person", personId.toString());
        return temporary;
    }

    private StaffView findStaff(AccessContext context, UUID personId) {
        return staff(context).stream()
                .filter(member -> member.personId().equals(personId))
                .findFirst()
                .orElseThrow(ApiException::notFound);
    }

    /** Nobody can hand out power they do not hold, and billing stays with the owner. */
    private static void requireGrantable(AccessContext context, RoleDefinition definition) {
        for (var grant : definition.permissions()) {
            if (grant.permission() == Permission.SUBSCRIPTION_MANAGE) {
                throw ApiException.forbidden();
            }
            if (!context.owner() && !context.has(grant.permission())) {
                throw ApiException.forbidden();
            }
        }
        definition.limits().forEach((key, value) -> {
            if (!context.withinLimit(key, value)) {
                throw ApiException.forbidden();
            }
        });
    }

    private static void requireEditable(JdbcTemplate jdbc, UUID roleId) {
        var owners = jdbc.queryForList("SELECT is_owner FROM role WHERE id = ?", Boolean.class, roleId);
        if (owners.isEmpty()) {
            throw ApiException.notFound();
        }
        if (owners.getFirst()) {
            throw new ApiException(HttpStatus.CONFLICT, "ROLE_PROTECTED", "El rol de dueño no se puede modificar.");
        }
    }

    private static void requireAssignable(AccessContext context, UUID roleId, List<UUID> branchIds) {
        var jdbc = context.database().jdbc();
        var owners = jdbc.queryForList("SELECT is_owner FROM role WHERE id = ?", Boolean.class, roleId);
        if (owners.isEmpty()) {
            throw ApiException.notFound();
        }
        if (owners.getFirst() && !context.owner()) {
            throw ApiException.forbidden();
        }
        if (!context.owner()) {
            requireNoGreaterPower(context, roleId);
        }
        for (var branchId : branchIds) {
            var found = jdbc.queryForObject("SELECT count(*) FROM branch WHERE id = ?", Integer.class, branchId);
            if (found == null || found == 0) {
                throw ApiException.notFound();
            }
        }
    }

    /** Stops someone from reaching more power by assigning an existing role to themselves or others. */
    private static void requireNoGreaterPower(AccessContext context, UUID roleId) {
        var jdbc = context.database().jdbc();
        for (var grant : permissionsOf(jdbc, roleId)) {
            if (!context.has(grant.permission())) {
                throw ApiException.forbidden();
            }
        }
        limitsOf(jdbc, roleId).forEach((key, value) -> {
            if (!context.withinLimit(key, value)) {
                throw ApiException.forbidden();
            }
        });
    }

    private static void requireManageable(AccessContext context, UUID personId) {
        var jdbc = context.database().jdbc();
        var members = jdbc.queryForObject(
                "SELECT count(*) FROM staff_member WHERE person_id = ? AND status = 'active'", Integer.class, personId);
        if (members == null || members == 0) {
            throw ApiException.notFound();
        }
        if (!context.owner() && isOwner(jdbc, personId)) {
            throw ApiException.forbidden();
        }
    }

    private static void requireAnotherOwner(JdbcTemplate jdbc, UUID personId) {
        if (!isOwner(jdbc, personId)) {
            return;
        }
        var others = jdbc.queryForObject(
                """
                SELECT count(DISTINCT s.person_id)
                FROM staff_member s
                JOIN staff_assignment a ON a.person_id = s.person_id
                JOIN role r ON r.id = a.role_id AND r.is_owner
                WHERE s.status = 'active' AND s.person_id <> ?
                """,
                Integer.class,
                personId);
        if (others == null || others == 0) {
            throw new ApiException(HttpStatus.CONFLICT, "LAST_OWNER", "El negocio debe tener al menos un dueño.");
        }
    }

    private static boolean isOwner(JdbcTemplate jdbc, UUID personId) {
        var count = jdbc.queryForObject(
                "SELECT count(*) FROM staff_assignment a JOIN role r ON r.id = a.role_id AND r.is_owner WHERE a.person_id = ?",
                Integer.class,
                personId);
        return count != null && count > 0;
    }

    private static boolean isOwnerRole(JdbcTemplate jdbc, UUID roleId) {
        return Boolean.TRUE.equals(jdbc.queryForObject("SELECT is_owner FROM role WHERE id = ?", Boolean.class, roleId));
    }

    private static void lockOwnerChanges(JdbcTemplate jdbc) {
        jdbc.query("SELECT pg_advisory_xact_lock(?)", row -> {}, OWNER_CHANGE_LOCK);
    }

    private static void insertStaff(JdbcTemplate jdbc, PersonProfile person) {
        jdbc.update(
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

    private static void replaceAssignments(JdbcTemplate jdbc, UUID personId, UUID roleId, List<UUID> branchIds) {
        jdbc.update("DELETE FROM staff_assignment WHERE person_id = ?", personId);
        var branches = new ArrayList<Optional<UUID>>();
        branchIds.stream().distinct().map(Optional::of).forEach(branches::add);
        if (branches.isEmpty()) {
            branches.add(Optional.empty());
        }
        for (var branch : branches) {
            jdbc.update(
                    "INSERT INTO staff_assignment (person_id, role_id, branch_id) VALUES (?, ?, ?)",
                    personId,
                    roleId,
                    branch.orElse(null));
        }
    }

    private static void writePermissions(
            JdbcTemplate jdbc, UUID roleId, Map<Permission, AccessScope> permissions, Map<LimitKey, Long> limits) {
        permissions.forEach((permission, scope) -> jdbc.update(
                "INSERT INTO role_permission (role_id, permission, scope) VALUES (?, ?, ?)", roleId, permission.name(), scope.name()));
        limits.forEach((key, value) -> jdbc.update(
                "INSERT INTO role_limit (role_id, limit_key, limit_value) VALUES (?, ?, ?)", roleId, key.name(), value));
    }

    private static Map<Permission, AccessScope> asMap(RoleDefinition definition) {
        var permissions = new EnumMap<Permission, AccessScope>(Permission.class);
        definition.permissions().forEach(grant -> permissions.put(grant.permission(), grant.scope()));
        return permissions;
    }

    private static List<PermissionGrant> permissionsOf(JdbcTemplate jdbc, UUID roleId) {
        return jdbc.query(
                "SELECT permission, scope FROM role_permission WHERE role_id = ? ORDER BY permission",
                (row, index) -> new PermissionGrant(Permission.valueOf(row.getString("permission")), AccessScope.valueOf(row.getString("scope"))),
                roleId);
    }

    private static Map<LimitKey, Long> limitsOf(JdbcTemplate jdbc, UUID roleId) {
        var limits = new EnumMap<LimitKey, Long>(LimitKey.class);
        jdbc.query(
                "SELECT limit_key, limit_value FROM role_limit WHERE role_id = ?",
                row -> {
                    limits.put(LimitKey.valueOf(row.getString("limit_key")), row.getLong("limit_value"));
                },
                roleId);
        return limits;
    }

    private static ApiException duplicateRoleName() {
        return new ApiException(HttpStatus.CONFLICT, "ROLE_NAME_TAKEN", "Ya existe un rol con ese nombre.");
    }
}
