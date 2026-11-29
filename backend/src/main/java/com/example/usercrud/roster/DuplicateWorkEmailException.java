package com.example.usercrud.roster;

public final class DuplicateWorkEmailException extends RosterException {

	private final String workEmail;

	public DuplicateWorkEmailException(String workEmail) {
		super("Work email '" + workEmail + "' is already registered");
		this.workEmail = workEmail;
	}

	public String getWorkEmail() {
		return workEmail;
	}
}
