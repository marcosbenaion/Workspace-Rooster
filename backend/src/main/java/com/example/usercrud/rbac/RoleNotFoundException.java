package com.example.usercrud.rbac;

public final class RoleNotFoundException extends RbacException {

	public RoleNotFoundException(Long roleId) {
		super("Role with id " + roleId + " was not found");
	}
}
