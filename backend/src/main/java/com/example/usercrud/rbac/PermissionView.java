package com.example.usercrud.rbac;

public record PermissionView(String name, String description) {

	public static PermissionView from(Permission permission) {
		return new PermissionView(permission.name(), permission.description());
	}
}
