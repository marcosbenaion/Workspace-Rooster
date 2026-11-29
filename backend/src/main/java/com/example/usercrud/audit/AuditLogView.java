package com.example.usercrud.audit;

import java.time.Instant;

public record AuditLogView(
	Long id,
	String actorEmail,
	String action,
	String targetType,
	String targetId,
	String details,
	Instant createdAt
) {
	public static AuditLogView from(AuditLog log) {
		return new AuditLogView(
			log.getId(),
			log.getActorEmail(),
			log.getAction(),
			log.getTargetType(),
			log.getTargetId(),
			log.getDetails(),
			log.getCreatedAt()
		);
	}
}
