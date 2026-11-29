package com.example.usercrud.security;

public class SessionNotFoundException extends RuntimeException {
	public SessionNotFoundException(Long id) {
		super("Session " + id + " not found");
	}
}
