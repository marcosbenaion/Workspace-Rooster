package com.example.usercrud.security;

import com.example.usercrud.roster.RosterMember;
import com.example.usercrud.roster.RosterMemberRepository;
import com.example.usercrud.roster.RosterMemberView;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.Locale;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
public class AuthController {

	private final RosterMemberRepository members;
	private final PasswordEncoder passwordEncoder;
	private final JwtService jwtService;
	private final RefreshTokenService refreshTokenService;

	public AuthController(
		RosterMemberRepository members,
		PasswordEncoder passwordEncoder,
		JwtService jwtService,
		RefreshTokenService refreshTokenService
	) {
		this.members = members;
		this.passwordEncoder = passwordEncoder;
		this.jwtService = jwtService;
		this.refreshTokenService = refreshTokenService;
	}

	@PostMapping("/auth/login")
	public LoginResponse login(
		@Valid @RequestBody LoginRequest request,
		HttpServletRequest httpRequest
	) {
		String email = request.email().trim().toLowerCase(Locale.ROOT);
		RosterMember member = members.findByWorkEmailIgnoreCase(email)
			.orElseThrow(() -> new BadCredentialsException("Invalid email or password"));

		if (member.getPasswordHash() == null || !passwordEncoder.matches(request.password(), member.getPasswordHash())) {
			throw new BadCredentialsException("Invalid email or password");
		}

		String token = jwtService.generateToken(member);
		String refreshToken = refreshTokenService.issueToken(
			member.getWorkEmail(),
			httpRequest.getHeader("User-Agent")
		);
		return new LoginResponse(
			token,
			refreshToken,
			"Bearer",
			jwtService.getExpirationSeconds(),
			member.roleNames(),
			member.flattenedPermissions(),
			RosterMemberView.from(member)
		);
	}

	@PostMapping("/auth/refresh")
	public LoginResponse refresh(
		@Valid @RequestBody RefreshTokenRequest request,
		HttpServletRequest httpRequest
	) {
		return refreshTokenService.rotate(
			request.refreshToken(),
			httpRequest.getHeader("User-Agent")
		);
	}

	@PostMapping("/auth/logout")
	public ResponseEntity<Void> logout(@RequestBody(required = false) LogoutRequest request) {
		if (request != null) {
			refreshTokenService.revokeByRawToken(request.refreshToken());
		}
		return ResponseEntity.noContent().build();
	}

	@GetMapping("/health")
	public Map<String, String> health() {
		return Map.of("status", "UP");
	}
}
