package com.example.usercrud.rbac;

import java.util.Comparator;
import java.util.List;

public record RoleView(
	Long id,
	String name,
	String description,
	boolean systemProtected,
	List<Permission> permissions
) {

	public static RoleView from(Role role) {
		var sortedPermissions = role.getPermissions().stream()
			.sorted(Comparator.comparingInt(Enum::ordinal))
			.toList();
		return new RoleView(
			role.getId(),
			role.getName(),
			role.getDescription(),
			role.isSystemProtected(),
			sortedPermissions
		);
	}
}
