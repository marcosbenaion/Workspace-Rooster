package com.example.usercrud.dashboard;

import com.example.usercrud.rbac.Permission;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/dashboard")
public class DashboardController {

	private final DashboardService service;

	public DashboardController(DashboardService service) {
		this.service = service;
	}

	@GetMapping("/metrics")
	public DashboardMetricsView metrics(Authentication authentication) {
		String callerEmail = extractEmail(authentication);
		boolean canManageOrders = hasAuthority(authentication, Permission.MANAGE_ORDERS.name());
		boolean canViewAuditLogs = hasAuthority(authentication, Permission.VIEW_AUDIT_LOGS.name());
		return service.getMetrics(callerEmail, canManageOrders, canViewAuditLogs);
	}

	private static boolean hasAuthority(Authentication authentication, String authority) {
		return authentication.getAuthorities().stream()
			.anyMatch(auth -> authority.equals(auth.getAuthority()));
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
}
