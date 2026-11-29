package com.example.usercrud.roster;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.util.Set;

public record RosterMemberInput(
	@NotBlank(message = "Display name is required")
	@Size(max = 120, message = "Display name cannot exceed 120 characters")
	String displayName,

	@NotBlank(message = "Work email is required")
	@Email(message = "Work email must be a valid email address")
	@Size(max = 255, message = "Work email cannot exceed 255 characters")
	String workEmail,

	@NotEmpty(message = "Assign at least one role")
	Set<Long> roleIds,

	@Size(max = 100, message = "Password cannot exceed 100 characters")
	String password
) {
	public RosterMemberInput(String displayName, String workEmail, Set<Long> roleIds) {
		this(displayName, workEmail, roleIds, null);
	}
}
