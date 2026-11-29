package com.example.usercrud.audit;

import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/audit-logs")
public class AuditLogController {

	private final AuditLogService service;

	public AuditLogController(AuditLogService service) {
		this.service = service;
	}

	@GetMapping
	@PreAuthorize("hasAuthority('VIEW_AUDIT_LOGS')")
	public List<AuditLogView> list(
		@RequestParam(required = false) String action,
		@RequestParam(required = false) String actor
	) {
		return service.list(action, actor);
	}
}
