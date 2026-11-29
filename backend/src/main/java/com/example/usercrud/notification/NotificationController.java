package com.example.usercrud.notification;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
@RequestMapping("/api/notifications")
public class NotificationController {

	private final SseNotificationService notifications;

	public NotificationController(SseNotificationService notifications) {
		this.notifications = notifications;
	}

	@GetMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
	public SseEmitter stream(Authentication authentication) {
		String email = extractEmail(authentication);
		Set<String> permissions = extractPermissions(authentication);
		return notifications.subscribe(email, permissions);
	}

	@GetMapping("/recent")
	public List<NotificationEvent> recent(Authentication authentication) {
		String email = extractEmail(authentication);
		Set<String> permissions = extractPermissions(authentication);
		return notifications.getRecent(email, permissions);
	}

	private static String extractEmail(Authentication authentication) {
		if (authentication.getPrincipal() instanceof Jwt jwt) {
			String email = jwt.getClaimAsString("email");
			if (email != null && !email.isBlank()) {
				return email;
			}
		}
		return authentication.getName();
	}

	private static Set<String> extractPermissions(Authentication authentication) {
		return authentication.getAuthorities().stream()
			.map(GrantedAuthority::getAuthority)
			.filter(auth -> auth != null && !auth.isBlank() && !auth.startsWith("ROLE_"))
			.collect(Collectors.toSet());
	}
}
