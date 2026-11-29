package com.example.usercrud.security;

import java.time.Instant;

public record SessionView(
	Long id,
	String deviceInfo,
	Instant createdAt,
	Instant expiresAt
) {
	public static SessionView from(RefreshToken token) {
		return new SessionView(
			token.getId(),
			token.getDeviceInfo(),
			token.getCreatedAt(),
			token.getExpiresAt()
		);
	}
}
