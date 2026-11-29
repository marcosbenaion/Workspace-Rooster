package com.example.usercrud.notification;

import java.time.Instant;

public record NotificationEvent(
	String id,
	NotificationType type,
	String title,
	String message,
	String link,
	Instant createdAt
) {}
