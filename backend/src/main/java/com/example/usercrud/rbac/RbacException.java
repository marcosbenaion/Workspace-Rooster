package com.example.usercrud.rbac;

public abstract sealed class RbacException extends RuntimeException
	permits RoleNotFoundException, DuplicateRoleNameException, RoleInUseException, ProtectedRoleException {

	protected RbacException(String message) {
		super(message);
	}
}
