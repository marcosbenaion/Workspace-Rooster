package com.example.usercrud.user;

public class EmailConflictException extends RuntimeException {

	public EmailConflictException(String email) {
		super("Email '" + email + "' is already registered");
	}
}
