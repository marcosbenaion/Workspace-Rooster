package com.example.usercrud.roster;

public final class RosterMemberNotFoundException extends RosterException {

	private final Long memberId;

	public RosterMemberNotFoundException(Long memberId) {
		super("Roster member with id " + memberId + " was not found");
		this.memberId = memberId;
	}

	public Long getMemberId() {
		return memberId;
	}
}
