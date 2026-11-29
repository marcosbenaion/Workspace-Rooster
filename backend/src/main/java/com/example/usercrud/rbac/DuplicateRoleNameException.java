package com.example.usercrud.rbac;

public final class DuplicateRoleNameException extends RbacException {

	public DuplicateRoleNameException(String name) {
		super("Role '" + name + "' already exists");
	}
}
