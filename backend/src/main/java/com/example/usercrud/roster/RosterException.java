package com.example.usercrud.roster;

public abstract sealed class RosterException extends RuntimeException
	permits RosterMemberNotFoundException, DuplicateWorkEmailException, ProtectedMemberException {

	protected RosterException(String message) {
		super(message);
	}
}
