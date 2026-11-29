package com.example.usercrud.notification;

import com.example.usercrud.order.OrderStatus;
import com.example.usercrud.rbac.Permission;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@Service
public class SseNotificationService {

	private static final int MAX_BUFFER_SIZE = 30;

	private record ClientSubscription(
		String id,
		String email,
		Set<String> permissions,
		SseEmitter emitter
	) {}

	private final ConcurrentHashMap<String, CopyOnWriteArrayList<ClientSubscription>> subscriptionsByEmail =
		new ConcurrentHashMap<>();
	private final ConcurrentHashMap<String, Deque<NotificationEvent>> recentByEmail =
		new ConcurrentHashMap<>();
	private final ConcurrentHashMap<String, Deque<NotificationEvent>> recentByPermission =
		new ConcurrentHashMap<>();

	public SseEmitter subscribe(String email, Set<String> permissions) {
		String normalizedEmail = normalizeEmail(email);
		Set<String> safePermissions = permissions != null ? Set.copyOf(permissions) : Set.of();
		SseEmitter emitter = new SseEmitter(0L);
		ClientSubscription subscription = new ClientSubscription(
			UUID.randomUUID().toString(),
			normalizedEmail,
			safePermissions,
			emitter
		);

		subscriptionsByEmail
			.computeIfAbsent(normalizedEmail, ignored -> new CopyOnWriteArrayList<>())
			.add(subscription);

		Runnable cleanup = () -> removeSubscription(normalizedEmail, subscription);
		emitter.onCompletion(cleanup);
		emitter.onTimeout(cleanup);
		emitter.onError(ex -> cleanup.run());

		try {
			emitter.send(SseEmitter.event().name("connected").data("ok"));
		} catch (Exception ex) {
			cleanup.run();
		}

		return emitter;
	}

	public List<NotificationEvent> getRecent(String email, Set<String> permissions) {
		String normalizedEmail = normalizeEmail(email);
		Map<String, NotificationEvent> deduplicated = new LinkedHashMap<>();

		collectBuffered(recentByEmail.get(normalizedEmail), deduplicated);
		if (permissions != null) {
			for (String permission : permissions) {
				if (permission != null && !permission.isBlank()) {
					collectBuffered(recentByPermission.get(permission), deduplicated);
				}
			}
		}

		return deduplicated.values().stream()
			.sorted(Comparator.comparing(NotificationEvent::createdAt).reversed())
			.limit(MAX_BUFFER_SIZE)
			.toList();
	}

	public void notifyNewOrder(Long orderId, String buyerEmail, int itemCount, BigDecimal totalBrl) {
		NotificationEvent event = new NotificationEvent(
			UUID.randomUUID().toString(),
			NotificationType.NEW_ORDER,
			"New order #" + orderId,
			buyerEmail + " placed an order (" + itemCount + " item(s), R$ " + totalBrl + ")",
			"/orders",
			Instant.now()
		);
		afterCommit(() -> dispatchToPermission(Permission.MANAGE_ORDERS.name(), event));
	}

	public void notifyOrderUpdated(Long orderId, String buyerEmail, OrderStatus newStatus) {
		NotificationEvent event = new NotificationEvent(
			UUID.randomUUID().toString(),
			NotificationType.ORDER_UPDATED,
			"Order #" + orderId + " updated",
			"Order #" + orderId + " status is now " + newStatus,
			"/orders",
			Instant.now()
		);
		afterCommit(() -> dispatchToUser(buyerEmail, event));
	}

	public void notifyLowStock(Long productId, String sku, String productName, int stockQuantity) {
		NotificationEvent event = new NotificationEvent(
			UUID.randomUUID().toString(),
			NotificationType.LOW_STOCK,
			"Low stock alert",
			productName + " (" + sku + ") is down to " + stockQuantity + " unit(s)",
			"/products",
			Instant.now()
		);
		afterCommit(() -> dispatchToPermission(Permission.MANAGE_PRODUCTS.name(), event));
	}

	private void dispatchToPermission(String permission, NotificationEvent event) {
		appendToBuffer(recentByPermission, permission, event);
		List<ClientSubscription> targets = new ArrayList<>();
		for (CopyOnWriteArrayList<ClientSubscription> subs : subscriptionsByEmail.values()) {
			for (ClientSubscription sub : subs) {
				if (sub.permissions().contains(permission)) {
					targets.add(sub);
				}
			}
		}
		for (ClientSubscription target : targets) {
			sendEvent(target, event);
		}
	}

	private void dispatchToUser(String email, NotificationEvent event) {
		String normalizedEmail = normalizeEmail(email);
		if (normalizedEmail.isEmpty()) {
			return;
		}
		appendToBuffer(recentByEmail, normalizedEmail, event);
		CopyOnWriteArrayList<ClientSubscription> subs = subscriptionsByEmail.get(normalizedEmail);
		if (subs == null || subs.isEmpty()) {
			return;
		}
		for (ClientSubscription sub : List.copyOf(subs)) {
			sendEvent(sub, event);
		}
	}

	private void sendEvent(ClientSubscription subscription, NotificationEvent event) {
		try {
			subscription.emitter().send(
				SseEmitter.event()
					.id(event.id())
					.name("notification")
					.data(event, MediaType.APPLICATION_JSON)
			);
		} catch (Exception ex) {
			removeSubscription(subscription.email(), subscription);
		}
	}

	private void removeSubscription(String normalizedEmail, ClientSubscription subscription) {
		subscriptionsByEmail.computeIfPresent(normalizedEmail, (key, list) -> {
			list.remove(subscription);
			return list.isEmpty() ? null : list;
		});
	}

	private static void appendToBuffer(
		ConcurrentHashMap<String, Deque<NotificationEvent>> buffers,
		String key,
		NotificationEvent event
	) {
		Deque<NotificationEvent> deque = buffers.computeIfAbsent(key, ignored -> new ArrayDeque<>());
		synchronized (deque) {
			deque.addFirst(event);
			while (deque.size() > MAX_BUFFER_SIZE) {
				deque.removeLast();
			}
		}
	}

	private static void collectBuffered(
		Deque<NotificationEvent> deque,
		Map<String, NotificationEvent> target
	) {
		if (deque == null) {
			return;
		}
		List<NotificationEvent> snapshot;
		synchronized (deque) {
			snapshot = List.copyOf(deque);
		}
		for (NotificationEvent event : snapshot) {
			target.putIfAbsent(event.id(), event);
		}
	}

	private static void afterCommit(Runnable action) {
		if (TransactionSynchronizationManager.isActualTransactionActive()) {
			TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
				@Override
				public void afterCommit() {
					action.run();
				}
			});
		} else {
			action.run();
		}
	}

	private static String normalizeEmail(String email) {
		return email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
	}
}
