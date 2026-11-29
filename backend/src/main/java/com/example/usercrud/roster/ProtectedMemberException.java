package com.example.usercrud.roster;

public final class ProtectedMemberException extends RosterException {

	private final String workEmail;

	public ProtectedMemberException(String workEmail) {
		this(workEmail, "Default administrator '" + workEmail + "' cannot be permanently deleted");
	}

	public ProtectedMemberException(String workEmail, String message) {
		super(message);
		this.workEmail = workEmail;
	}

	public String getWorkEmail() {
		return workEmail;
	}
}
