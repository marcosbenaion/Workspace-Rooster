package com.example.usercrud.account;

import com.example.usercrud.audit.AuditLogService;
import com.example.usercrud.roster.RosterMember;
import com.example.usercrud.roster.RosterMemberNotFoundException;
import com.example.usercrud.roster.RosterMemberRepository;
import com.example.usercrud.roster.RosterMemberView;
import com.example.usercrud.security.RefreshTokenService;
import com.example.usercrud.security.SessionView;
import java.util.List;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class AccountService {

	private final RosterMemberRepository members;
	private final PasswordEncoder passwordEncoder;
	private final AuditLogService auditLogs;
	private final RefreshTokenService refreshTokens;

	public AccountService(
		RosterMemberRepository members,
		PasswordEncoder passwordEncoder,
		AuditLogService auditLogs,
		RefreshTokenService refreshTokens
	) {
		this.members = members;
		this.passwordEncoder = passwordEncoder;
		this.auditLogs = auditLogs;
		this.refreshTokens = refreshTokens;
	}

	@Transactional(readOnly = true)
	public RosterMemberView getProfile(Jwt jwt) {
		return RosterMemberView.from(requireAuthenticatedMember(jwt));
	}

	public RosterMemberView updateProfile(Jwt jwt, ProfileUpdateRequest request) {
		RosterMember member = requireAuthenticatedMember(jwt);
		member.setDisplayName(request.displayName().trim());
		RosterMember saved = members.saveAndFlush(member);
		auditLogs.record(
			"PROFILE_UPDATED",
			"USER",
			saved.getId(),
			"Updated own display name to " + saved.getDisplayName()
		);
		return RosterMemberView.from(saved);
	}

	public void changePassword(Jwt jwt, ChangePasswordRequest request) {
		RosterMember member = requireAuthenticatedMember(jwt);
		if (member.getPasswordHash() == null
			|| !passwordEncoder.matches(request.currentPassword(), member.getPasswordHash())) {
			throw new InvalidCurrentPasswordException("Current password is incorrect");
		}
		member.setPasswordHash(passwordEncoder.encode(request.newPassword()));
		RosterMember saved = members.saveAndFlush(member);
		auditLogs.record(
			"PASSWORD_CHANGED",
			"USER",
			saved.getId(),
			"Changed own password"
		);
	}

	@Transactional(readOnly = true)
	public List<SessionView> listSessions(Jwt jwt) {
		RosterMember member = requireAuthenticatedMember(jwt);
		return refreshTokens.listActiveSessions(member.getWorkEmail());
	}

	public void revokeSession(Jwt jwt, Long sessionId) {
		RosterMember member = requireAuthenticatedMember(jwt);
		refreshTokens.revokeSession(member.getWorkEmail(), sessionId);
	}

	private RosterMember requireAuthenticatedMember(Jwt jwt) {
		String email = jwt.getClaimAsString("email");
		if (email == null || email.isBlank()) {
			email = jwt.getSubject();
		}
		if (email == null || email.isBlank()) {
			throw new RosterMemberNotFoundException(0L);
		}
		return members.findByWorkEmailIgnoreCase(email)
			.orElseThrow(() -> new RosterMemberNotFoundException(0L));
	}
}
