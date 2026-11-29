package com.example.usercrud.roster;

import com.example.usercrud.audit.AuditLogService;
import com.example.usercrud.rbac.Role;
import com.example.usercrud.rbac.RoleNotFoundException;
import com.example.usercrud.rbac.RoleRepository;
import com.example.usercrud.rbac.RoleService;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class RosterMemberService {

	public static final String DEFAULT_MEMBER_PASSWORD = "changeme123";

	private final RosterMemberRepository members;
	private final RoleRepository roles;
	private final PasswordEncoder passwordEncoder;
	private final AuditLogService auditLogs;

	public RosterMemberService(
		RosterMemberRepository members,
		RoleRepository roles,
		PasswordEncoder passwordEncoder,
		AuditLogService auditLogs
	) {
		this.members = members;
		this.roles = roles;
		this.passwordEncoder = passwordEncoder;
		this.auditLogs = auditLogs;
	}

	@Transactional(readOnly = true)
	public List<RosterMemberView> listAll() {
		return members.findAllByOrderByIdAsc().stream().map(RosterMemberView::from).toList();
	}

	@Transactional(readOnly = true)
	public Page<RosterMemberView> list(String search, Pageable pageable) {
		String cleanSearch = hasText(search) ? search.trim() : null;
		return members.search(cleanSearch, pageable).map(RosterMemberView::from);
	}

	@Transactional(readOnly = true)
	public RosterMemberView findOne(Long id) {
		return RosterMemberView.from(require(id));
	}

	public RosterMemberView create(RosterMemberInput input) {
		var email = canonicalEmail(input.workEmail());
		if (members.existsByWorkEmailIgnoreCase(email)) {
			throw new DuplicateWorkEmailException(email);
		}
		var resolvedRoles = resolveRoles(input.roleIds());
		var rawPassword = hasText(input.password()) ? input.password() : DEFAULT_MEMBER_PASSWORD;
		var hash = passwordEncoder.encode(rawPassword);
		var saved = members.saveAndFlush(new RosterMember(input.displayName().trim(), email, resolvedRoles, hash));
		auditLogs.record(
			"USER_CREATED",
			"USER",
			saved.getId(),
			"Created user " + saved.getDisplayName() + " (" + saved.getWorkEmail()
				+ ") with roles [" + String.join(", ", saved.roleNames()) + "]"
		);
		return RosterMemberView.from(saved);
	}

	public RosterMemberView update(Long id, RosterMemberInput input) {
		var target = require(id);
		var email = canonicalEmail(input.workEmail());
		if (members.existsByWorkEmailIgnoreCaseAndIdNot(email, id)) {
			throw new DuplicateWorkEmailException(email);
		}

		var resolvedRoles = resolveRoles(input.roleIds());
		if (DefaultAdminInitializer.DEFAULT_ADMIN_EMAIL.equalsIgnoreCase(target.getWorkEmail())) {
			boolean keepsAdmin = resolvedRoles.stream()
				.anyMatch(role -> RoleService.ADMIN_ROLE.equalsIgnoreCase(role.getName()));
			if (!keepsAdmin) {
				throw new ProtectedMemberException(
					target.getWorkEmail(),
					"The " + RoleService.ADMIN_ROLE + " role cannot be unassigned from default administrator '"
						+ target.getWorkEmail() + "'"
				);
			}
		}

		target.setDisplayName(input.displayName().trim());
		target.setWorkEmail(email);
		target.setRoles(resolvedRoles);
		if (hasText(input.password())) {
			target.setPasswordHash(passwordEncoder.encode(input.password()));
		}
		var saved = members.saveAndFlush(target);
		auditLogs.record(
			"USER_UPDATED",
			"USER",
			saved.getId(),
			"Updated user " + saved.getDisplayName() + " (" + saved.getWorkEmail()
				+ ") with roles [" + String.join(", ", saved.roleNames()) + "]"
		);
		return RosterMemberView.from(saved);
	}

	/** Hard delete: the row is physically removed from H2, except for the protected default admin. */
	public void delete(Long id) {
		var target = require(id);
		if (DefaultAdminInitializer.DEFAULT_ADMIN_EMAIL.equalsIgnoreCase(target.getWorkEmail())) {
			throw new ProtectedMemberException(target.getWorkEmail());
		}
		Long targetId = target.getId();
		String name = target.getDisplayName();
		String email = target.getWorkEmail();
		members.delete(target);
		members.flush();
		auditLogs.record(
			"USER_DELETED",
			"USER",
			targetId,
			"Deleted user " + name + " (" + email + ")"
		);
	}

	private Set<Role> resolveRoles(Set<Long> roleIds) {
		var found = roles.findAllById(roleIds);
		if (found.size() != roleIds.size()) {
			var foundIds = found.stream().map(Role::getId).collect(java.util.stream.Collectors.toSet());
			Long missingId = roleIds.stream().filter(id -> !foundIds.contains(id)).findFirst().orElse(0L);
			throw new RoleNotFoundException(missingId);
		}
		return new LinkedHashSet<>(found);
	}

	private RosterMember require(Long id) {
		return members.findById(id).orElseThrow(() -> new RosterMemberNotFoundException(id));
	}

	private static String canonicalEmail(String raw) {
		return raw.trim().toLowerCase(Locale.ROOT);
	}

	private static boolean hasText(String value) {
		return value != null && !value.isBlank();
	}
}
