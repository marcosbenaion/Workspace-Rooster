package com.example.usercrud.rbac;

public enum Permission {
	VIEW_USERS,
	MANAGE_USERS,
	MANAGE_ROLES,
	MANAGE_PRODUCTS,
	MANAGE_ORDERS,
	VIEW_AUDIT_LOGS;

	public String description() {
		return switch (this) {
			case VIEW_USERS -> "View user directory and role assignments";
			case MANAGE_USERS -> "Create, edit, and delete users and assign roles";
			case MANAGE_ROLES -> "Create, edit, and delete custom roles and permissions";
			case MANAGE_PRODUCTS -> "Manage workspace products and inventory";
			case MANAGE_ORDERS -> "Review, approve, ship, and cancel workspace orders";
			case VIEW_AUDIT_LOGS -> "View workspace audit trail and change history";
		};
	}
}
