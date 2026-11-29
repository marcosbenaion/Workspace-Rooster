package com.example.usercrud.rbac;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.util.Set;

public record RoleInput(
	@NotBlank(message = "Role name is required")
	@Size(max = 64, message = "Role name cannot exceed 64 characters")
	String name,

	@Size(max = 255, message = "Description cannot exceed 255 characters")
	String description,

	@NotEmpty(message = "Select at least one permission")
	Set<Permission> permissions
) {
}
