package com.example.usercrud.roster;

import com.example.usercrud.rbac.Role;
import java.util.Comparator;
import java.util.List;

public record RosterMemberView(
	Long id,
	String displayName,
	String workEmail,
	List<RoleSummary> roles,
	List<String> permissions
) {

	public record RoleSummary(Long id, String name, boolean systemProtected) {
	}

	public static RosterMemberView from(RosterMember member) {
		var sortedRoles = member.getRoles().stream()
			.sorted(Comparator.comparing(Role::isSystemProtected).reversed().thenComparing(Role::getName))
			.map(role -> new RoleSummary(role.getId(), role.getName(), role.isSystemProtected()))
			.toList();
		return new RosterMemberView(
			member.getId(),
			member.getDisplayName(),
			member.getWorkEmail(),
			sortedRoles,
			member.flattenedPermissions()
		);
	}
}
