package com.example.usercrud.user;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record UserInput(
	@NotBlank(message = "Name is required")
	@Size(max = 120, message = "Name cannot exceed 120 characters")
	String name,

	@NotBlank(message = "Email is required")
	@Email(message = "Provide a valid email address")
	@Size(max = 255, message = "Email cannot exceed 255 characters")
	String email,

	@NotNull(message = "Role is required")
	Role role
) {
}
