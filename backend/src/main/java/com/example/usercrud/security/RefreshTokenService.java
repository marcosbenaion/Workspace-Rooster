package com.example.usercrud.security;

import com.example.usercrud.roster.RosterMember;
import com.example.usercrud.roster.RosterMemberRepository;
import com.example.usercrud.roster.RosterMemberView;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class RefreshTokenService {

	private static final int TOKEN_BYTE_LENGTH = 32;
	private static final int MAX_DEVICE_INFO_LENGTH = 255;

	private final RefreshTokenRepository refreshTokens;
	private final RosterMemberRepository members;
	private final JwtService jwtService;
	private final long refreshExpirationSeconds;
	private final SecureRandom secureRandom = new SecureRandom();

	public RefreshTokenService(
		RefreshTokenRepository refreshTokens,
		RosterMemberRepository members,
		JwtService jwtService,
		@Value("${app.jwt.refresh-expiration-seconds:604800}") long refreshExpirationSeconds
	) {
		this.refreshTokens = refreshTokens;
		this.members = members;
		this.jwtService = jwtService;
		this.refreshExpirationSeconds = refreshExpirationSeconds;
	}

	public String issueToken(String userEmail, String userAgent) {
		String rawToken = generateRawToken();
		Instant now = Instant.now();
		RefreshToken entity = new RefreshToken(
			sha256Hex(rawToken),
			userEmail.trim().toLowerCase(Locale.ROOT),
			sanitizeDeviceInfo(userAgent),
			now.plusSeconds(refreshExpirationSeconds),
			now
		);
		refreshTokens.save(entity);
		return rawToken;
	}

	public LoginResponse rotate(String rawRefreshToken, String userAgent) {
		if (rawRefreshToken == null || rawRefreshToken.isBlank()) {
			throw new InvalidRefreshTokenException("Refresh token is invalid or expired");
		}
		RefreshToken existing = refreshTokens.findByTokenHash(sha256Hex(rawRefreshToken.trim()))
			.orElseThrow(() -> new InvalidRefreshTokenException("Refresh token is invalid or expired"));

		if (existing.isRevoked() || !existing.getExpiresAt().isAfter(Instant.now())) {
			throw new InvalidRefreshTokenException("Refresh token is invalid or expired");
		}

		existing.setRevoked(true);
		refreshTokens.saveAndFlush(existing);

		RosterMember member = members.findByWorkEmailIgnoreCase(existing.getUserEmail())
			.orElseThrow(() -> new InvalidRefreshTokenException("Refresh token is invalid or expired"));

		String deviceInfo = (userAgent != null && !userAgent.isBlank())
			? userAgent
			: existing.getDeviceInfo();

		String newRefreshToken = issueToken(member.getWorkEmail(), deviceInfo);
		String accessToken = jwtService.generateToken(member);

		return new LoginResponse(
			accessToken,
			newRefreshToken,
			"Bearer",
			jwtService.getExpirationSeconds(),
			member.roleNames(),
			member.flattenedPermissions(),
			RosterMemberView.from(member)
		);
	}

	public void revokeByRawToken(String rawRefreshToken) {
		if (rawRefreshToken == null || rawRefreshToken.isBlank()) {
			return;
		}
		refreshTokens.findByTokenHash(sha256Hex(rawRefreshToken.trim()))
			.ifPresent(token -> {
				if (!token.isRevoked()) {
					token.setRevoked(true);
					refreshTokens.save(token);
				}
			});
	}

	@Transactional(readOnly = true)
	public List<SessionView> listActiveSessions(String userEmail) {
		return refreshTokens
			.findByUserEmailIgnoreCaseAndRevokedFalseAndExpiresAtAfterOrderByCreatedAtDescIdDesc(
				userEmail,
				Instant.now()
			)
			.stream()
			.map(SessionView::from)
			.toList();
	}

	public void revokeSession(String userEmail, Long sessionId) {
		RefreshToken session = refreshTokens.findByIdAndUserEmailIgnoreCase(sessionId, userEmail)
			.orElseThrow(() -> new SessionNotFoundException(sessionId));
		if (!session.isRevoked()) {
			session.setRevoked(true);
			refreshTokens.save(session);
		}
	}

	private String generateRawToken() {
		byte[] bytes = new byte[TOKEN_BYTE_LENGTH];
		secureRandom.nextBytes(bytes);
		return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
	}

	private static String sanitizeDeviceInfo(String userAgent) {
		if (userAgent == null || userAgent.isBlank()) {
			return "Unknown device";
		}
		String trimmed = userAgent.trim();
		return trimmed.length() > MAX_DEVICE_INFO_LENGTH
			? trimmed.substring(0, MAX_DEVICE_INFO_LENGTH)
			: trimmed;
	}

	static String sha256Hex(String rawToken) {
		try {
			MessageDigest digest = MessageDigest.getInstance("SHA-256");
			byte[] hashed = digest.digest(rawToken.getBytes(StandardCharsets.UTF_8));
			return HexFormat.of().formatHex(hashed);
		} catch (NoSuchAlgorithmException ex) {
			throw new IllegalStateException("SHA-256 algorithm unavailable", ex);
		}
	}
}
