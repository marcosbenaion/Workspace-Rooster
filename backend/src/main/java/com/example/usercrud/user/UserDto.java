package com.example.usercrud.user;

public record UserDto(Long id, String name, String email, Role role) {

	public static UserDto of(User entity) {
		return new UserDto(entity.getId(), entity.getName(), entity.getEmail(), entity.getRole());
	}
}
