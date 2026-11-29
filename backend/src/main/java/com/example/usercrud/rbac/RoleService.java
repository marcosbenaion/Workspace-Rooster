package com.example.usercrud.rbac;

import com.example.usercrud.audit.AuditLogService;
import com.example.usercrud.roster.RosterMemberRepository;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class RoleService {

	public static final String ADMIN_ROLE = "ADMIN";
	public static final String STANDARD_USER_ROLE = "STANDARD_USER";
	public static final String PRODUCT_MANAGER_ROLE = "PRODUCT_MANAGER";
	private static final Set<Permission> REQUIRED_ADMIN_PERMISSIONS =
		EnumSet.of(Permission.MANAGE_USERS, Permission.MANAGE_ROLES);

	private final RoleRepository roles;
	private final RosterMemberRepository members;
	private final AuditLogService auditLogs;

	public RoleService(RoleRepository roles, RosterMemberRepository members, AuditLogService auditLogs) {
		this.roles = roles;
		this.members = members;
		this.auditLogs = auditLogs;
	}

	@Transactional(readOnly = true)
	public List<RoleView> listAll() {
		return roles.findAllByOrderBySystemProtectedDescNameAsc().stream()
			.map(RoleView::from)
			.toList();
	}

	@Transactional(readOnly = true)
	public List<PermissionView> listPermissions() {
		return Arrays.stream(Permission.values())
			.map(PermissionView::from)
			.toList();
	}

	public RoleView create(RoleInput input) {
		String normalizedName = normalizeName(input.name());
		if (roles.existsByNameIgnoreCase(normalizedName)) {
			throw new DuplicateRoleNameException(normalizedName);
		}
		String description = normalizeDescription(input.description());
		var saved = roles.saveAndFlush(new Role(normalizedName, description, false, input.permissions()));
		auditLogs.record(
			"ROLE_CREATED",
			"ROLE",
			saved.getId(),
			"Created role " + saved.getName() + " with permissions [" + formatPermissions(saved.getPermissions()) + "]"
		);
		return RoleView.from(saved);
	}

	public RoleView update(Long id, RoleInput input) {
		Role target = roles.findById(id).orElseThrow(() -> new RoleNotFoundException(id));
		String normalizedName = normalizeName(input.name());

		if (target.isSystemProtected()) {
			if (!target.getName().equalsIgnoreCase(normalizedName)) {
				throw new ProtectedRoleException(
					"System-protected role '" + target.getName() + "' cannot be renamed"
				);
			}
			if (ADMIN_ROLE.equalsIgnoreCase(target.getName())
				&& !input.permissions().containsAll(REQUIRED_ADMIN_PERMISSIONS)) {
				throw new ProtectedRoleException(
					"Core ADMIN permissions (MANAGE_USERS and MANAGE_ROLES) cannot be removed"
				);
			}
		}

		if (roles.existsByNameIgnoreCaseAndIdNot(normalizedName, id)) {
			throw new DuplicateRoleNameException(normalizedName);
		}

		target.setName(normalizedName);
		target.setDescription(normalizeDescription(input.description()));
		target.setPermissions(input.permissions());
		var saved = roles.saveAndFlush(target);
		auditLogs.record(
			"ROLE_UPDATED",
			"ROLE",
			saved.getId(),
			"Updated role " + saved.getName() + " with permissions [" + formatPermissions(saved.getPermissions()) + "]"
		);
		return RoleView.from(saved);
	}

	public void delete(Long id) {
		Role target = roles.findById(id).orElseThrow(() -> new RoleNotFoundException(id));
		if (target.isSystemProtected()) {
			throw new ProtectedRoleException(
				"System-protected role '" + target.getName() + "' cannot be deleted"
			);
		}
		if (members.existsByRoles_Id(id)) {
			throw new RoleInUseException(target.getName());
		}
		Long targetId = target.getId();
		String name = target.getName();
		roles.delete(target);
		roles.flush();
		auditLogs.record("ROLE_DELETED", "ROLE", targetId, "Deleted role " + name);
	}

	private static String formatPermissions(Set<Permission> permissions) {
		return permissions.stream()
			.map(Permission::name)
			.sorted()
			.collect(Collectors.joining(", "));
	}

	private static String normalizeName(String raw) {
		return raw.trim().toUpperCase(Locale.ROOT).replaceAll("\\s+", "_");
	}

	private static String normalizeDescription(String raw) {
		return raw == null ? "" : raw.trim();
	}
}
