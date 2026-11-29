package com.example.usercrud.account;

import com.example.usercrud.roster.RosterMemberView;
import com.example.usercrud.security.SessionView;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/me")
public class AccountController {

	private final AccountService accountService;

	public AccountController(AccountService accountService) {
		this.accountService = accountService;
	}

	@GetMapping
	public RosterMemberView getMe(@AuthenticationPrincipal Jwt jwt) {
		return accountService.getProfile(jwt);
	}

	@PatchMapping("/profile")
	public RosterMemberView updateProfile(
		@AuthenticationPrincipal Jwt jwt,
		@Valid @RequestBody ProfileUpdateRequest request
	) {
		return accountService.updateProfile(jwt, request);
	}

	@PostMapping("/change-password")
	public ResponseEntity<Void> changePassword(
		@AuthenticationPrincipal Jwt jwt,
		@Valid @RequestBody ChangePasswordRequest request
	) {
		accountService.changePassword(jwt, request);
		return ResponseEntity.noContent().build();
	}

	@GetMapping("/sessions")
	public List<SessionView> listSessions(@AuthenticationPrincipal Jwt jwt) {
		return accountService.listSessions(jwt);
	}

	@DeleteMapping("/sessions/{id}")
	public ResponseEntity<Void> revokeSession(
		@AuthenticationPrincipal Jwt jwt,
		@PathVariable Long id
	) {
		accountService.revokeSession(jwt, id);
		return ResponseEntity.noContent().build();
	}
}
