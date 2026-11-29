package com.example.usercrud.rbac;

public final class RoleInUseException extends RbacException {

	public RoleInUseException(String name) {
		super("Role '" + name + "' is currently assigned to one or more users and cannot be deleted");
	}
}
