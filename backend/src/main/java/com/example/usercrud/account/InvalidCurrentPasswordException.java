package com.example.usercrud.account;

public class InvalidCurrentPasswordException extends RuntimeException {

	public InvalidCurrentPasswordException(String message) {
		super(message);
	}
}
