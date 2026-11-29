package com.example.usercrud.security;

import com.example.usercrud.roster.RosterMemberView;
import java.util.List;

public record LoginResponse(
	String token,
	String refreshToken,
	String tokenType,
	long expiresIn,
	List<String> roles,
	List<String> permissions,
	RosterMemberView user
) {
}
