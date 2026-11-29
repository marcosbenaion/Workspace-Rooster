package com.example.usercrud.audit;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "audit_logs")
public class AuditLog {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "actor_email", nullable = false, updatable = false, length = 255)
	private String actorEmail;

	@Column(name = "action", nullable = false, updatable = false, length = 64)
	private String action;

	@Column(name = "target_type", nullable = false, updatable = false, length = 64)
	private String targetType;

	@Column(name = "target_id", nullable = false, updatable = false, length = 128)
	private String targetId;

	@Column(name = "details", nullable = false, updatable = false, length = 1000)
	private String details;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	protected AuditLog() {
	}

	public AuditLog(
		String actorEmail,
		String action,
		String targetType,
		String targetId,
		String details
	) {
		this.actorEmail = actorEmail;
		this.action = action;
		this.targetType = targetType;
		this.targetId = targetId;
		this.details = details;
	}

	@PrePersist
	void onCreate() {
		if (createdAt == null) {
			createdAt = Instant.now();
		}
	}

	public Long getId() {
		return id;
	}

	public String getActorEmail() {
		return actorEmail;
	}

	public String getAction() {
		return action;
	}

	public String getTargetType() {
		return targetType;
	}

	public String getTargetId() {
		return targetId;
	}

	public String getDetails() {
		return details;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}
}
