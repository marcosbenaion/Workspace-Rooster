package com.example.usercrud.security;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(
	name = "refresh_tokens",
	indexes = {
		@Index(name = "idx_refresh_tokens_user_email", columnList = "user_email")
	}
)
public class RefreshToken {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "token_hash", nullable = false, unique = true, length = 64)
	private String tokenHash;

	@Column(name = "user_email", nullable = false, length = 180)
	private String userEmail;

	@Column(name = "device_info", nullable = false, length = 255)
	private String deviceInfo;

	@Column(name = "expires_at", nullable = false)
	private Instant expiresAt;

	@Column(nullable = false)
	private boolean revoked;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	protected RefreshToken() {
	}

	public RefreshToken(
		String tokenHash,
		String userEmail,
		String deviceInfo,
		Instant expiresAt,
		Instant createdAt
	) {
		this.tokenHash = tokenHash;
		this.userEmail = userEmail;
		this.deviceInfo = deviceInfo;
		this.expiresAt = expiresAt;
		this.revoked = false;
		this.createdAt = createdAt;
	}

	public Long getId() {
		return id;
	}

	public String getTokenHash() {
		return tokenHash;
	}

	public String getUserEmail() {
		return userEmail;
	}

	public String getDeviceInfo() {
		return deviceInfo;
	}

	public Instant getExpiresAt() {
		return expiresAt;
	}

	public boolean isRevoked() {
		return revoked;
	}

	public void setRevoked(boolean revoked) {
		this.revoked = revoked;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}
}
