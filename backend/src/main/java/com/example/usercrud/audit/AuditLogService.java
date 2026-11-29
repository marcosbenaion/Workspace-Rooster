package com.example.usercrud.audit;

import java.util.List;
import java.util.Locale;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class AuditLogService {

	private static final String SYSTEM_ACTOR = "SYSTEM";
	private static final int MAX_DETAILS_LENGTH = 1000;

	private final AuditLogRepository repository;

	public AuditLogService(AuditLogRepository repository) {
		this.repository = repository;
	}

	/** Records an immutable audit entry using the current authenticated actor or "SYSTEM". */
	public void record(String action, String targetType, Object targetId, String details) {
		String actor = resolveCurrentActor();
		String cleanAction = action == null ? "UNKNOWN" : action.trim().toUpperCase(Locale.ROOT);
		String cleanTargetType = targetType == null ? "UNKNOWN" : targetType.trim().toUpperCase(Locale.ROOT);
		String cleanTargetId = targetId == null ? "-" : String.valueOf(targetId);
		String cleanDetails = truncateDetails(details);
		repository.save(new AuditLog(actor, cleanAction, cleanTargetType, cleanTargetId, cleanDetails));
	}

	@Transactional(readOnly = true)
	public List<AuditLogView> list(String action, String actor) {
		String cleanAction = trimToNull(action);
		String cleanActor = trimToNull(actor);
		return repository.search(cleanAction, cleanActor).stream()
			.map(AuditLogView::from)
			.toList();
	}

	private static String resolveCurrentActor() {
		Authentication auth = SecurityContextHolder.getContext().getAuthentication();
		if (auth == null || !auth.isAuthenticated() || auth instanceof AnonymousAuthenticationToken) {
			return SYSTEM_ACTOR;
		}
		if (auth.getPrincipal() instanceof Jwt jwt) {
			String email = jwt.getClaimAsString("email");
			if (email != null && !email.isBlank()) {
				return email;
			}
		}
		String name = auth.getName();
		return (name != null && !name.isBlank()) ? name : SYSTEM_ACTOR;
	}

	private static String truncateDetails(String details) {
		if (details == null) {
			return "";
		}
		if (details.length() <= MAX_DETAILS_LENGTH) {
			return details;
		}
		return details.substring(0, MAX_DETAILS_LENGTH - 3) + "...";
	}

	private static String trimToNull(String raw) {
		if (raw == null) {
			return null;
		}
		String trimmed = raw.trim();
		return trimmed.isEmpty() ? null : trimmed;
	}
}
