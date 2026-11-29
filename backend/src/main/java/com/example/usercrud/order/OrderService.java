package com.example.usercrud.order;

import com.example.usercrud.audit.AuditLogService;
import com.example.usercrud.notification.SseNotificationService;
import com.example.usercrud.product.Product;
import com.example.usercrud.product.ProductNotFoundException;
import com.example.usercrud.product.ProductRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class OrderService {

	private static final int LOW_STOCK_THRESHOLD = 5;

	private final OrderRepository orders;
	private final ProductRepository products;
	private final AuditLogService auditLogs;
	private final SseNotificationService notifications;

	public OrderService(
		OrderRepository orders,
		ProductRepository products,
		AuditLogService auditLogs,
		SseNotificationService notifications
	) {
		this.orders = orders;
		this.products = products;
		this.auditLogs = auditLogs;
		this.notifications = notifications;
	}

	@Transactional(readOnly = true)
	public List<OrderView> list(String callerEmail, boolean canManageOrders) {
		List<Order> found = canManageOrders
			? orders.findAllByOrderByCreatedAtDescIdDesc()
			: orders.findByBuyerEmailIgnoreCaseOrderByCreatedAtDescIdDesc(callerEmail);
		return found.stream().map(OrderView::from).toList();
	}

	@Transactional(readOnly = true)
	public byte[] generateReceiptPdf(Long id, String callerEmail, boolean canManageOrders) {
		Order order = orders.findById(id).orElseThrow(() -> new OrderNotFoundException(id));
		if (!canManageOrders && !order.getBuyerEmail().equalsIgnoreCase(callerEmail)) {
			throw new AccessDeniedException("You do not have access to this order receipt");
		}
		List<OrderReceiptPdfGenerator.ReceiptLine> lines = order.getItems().stream()
			.map(item -> {
				BigDecimal unitPrice = item.getUnitPriceBrlSnapshot().setScale(2, RoundingMode.HALF_UP);
				BigDecimal subtotal = unitPrice
					.multiply(BigDecimal.valueOf(item.getQuantity()))
					.setScale(2, RoundingMode.HALF_UP);
				String sku = item.getProduct().getSku();
				return new OrderReceiptPdfGenerator.ReceiptLine(
					sku,
					item.getProductNameSnapshot(),
					item.getQuantity(),
					unitPrice,
					subtotal
				);
			})
			.toList();
		return OrderReceiptPdfGenerator.generate(new OrderReceiptPdfGenerator.ReceiptData(
			order.getId(),
			order.getCreatedAt(),
			order.getBuyerEmail(),
			order.getStatus(),
			lines,
			order.getTotalBrl().setScale(2, RoundingMode.HALF_UP)
		));
	}

	public OrderView create(OrderCreateInput input, String buyerEmail) {
		// Merge duplicate productIds and acquire locks in ascending productId order to prevent deadlocks.
		Map<Long, Integer> quantitiesByProduct = new TreeMap<>();
		for (OrderItemInput item : input.items()) {
			quantitiesByProduct.merge(item.productId(), item.quantity(), Integer::sum);
		}

		Order order = new Order(buyerEmail, OrderStatus.PENDING, BigDecimal.ZERO);
		BigDecimal total = BigDecimal.ZERO;
		List<Product> lowStockProducts = new ArrayList<>();

		for (Map.Entry<Long, Integer> entry : quantitiesByProduct.entrySet()) {
			Long productId = entry.getKey();
			int quantity = entry.getValue();

			Product product = products.findByIdForUpdate(productId)
				.orElseThrow(() -> new ProductNotFoundException(productId));

			if (!product.isActive()) {
				throw new ProductInactiveException(product.getName());
			}
			int available = product.getStockQuantity();
			if (available < quantity) {
				throw new InsufficientStockException(product.getName(), quantity, available);
			}

			int updatedStock = available - quantity;
			product.setStockQuantity(updatedStock);
			if (updatedStock <= LOW_STOCK_THRESHOLD) {
				lowStockProducts.add(product);
			}

			BigDecimal unitPrice = product.getPriceBrl().setScale(2, RoundingMode.HALF_UP);
			OrderItem orderItem = new OrderItem(product, product.getName(), unitPrice, quantity);
			order.addItem(orderItem);

			total = total.add(unitPrice.multiply(BigDecimal.valueOf(quantity)));
		}

		order.setTotalBrl(total.setScale(2, RoundingMode.HALF_UP));
		products.flush();
		Order saved = orders.saveAndFlush(order);
		auditLogs.record(
			"ORDER_CREATED",
			"ORDER",
			saved.getId(),
			"Created order #" + saved.getId() + " for " + saved.getBuyerEmail()
				+ " (" + saved.getItems().size() + " item(s), total R$ " + saved.getTotalBrl() + ")"
		);
		notifications.notifyNewOrder(saved.getId(), saved.getBuyerEmail(), saved.getItems().size(), saved.getTotalBrl());
		for (Product lowStockProduct : lowStockProducts) {
			notifications.notifyLowStock(
				lowStockProduct.getId(),
				lowStockProduct.getSku(),
				lowStockProduct.getName(),
				lowStockProduct.getStockQuantity()
			);
		}
		return OrderView.from(saved);
	}

	public OrderView updateStatus(Long id, OrderStatus targetStatus) {
		Order order = orders.findById(id).orElseThrow(() -> new OrderNotFoundException(id));
		OrderStatus current = order.getStatus();

		if (!isValidTransition(current, targetStatus)) {
			throw new InvalidOrderTransitionException(current, targetStatus);
		}

		if (targetStatus == OrderStatus.CANCELLED) {
			List<OrderItem> sortedItems = order.getItems().stream()
				.sorted(Comparator.comparing(item -> item.getProduct().getId()))
				.toList();
			for (OrderItem item : sortedItems) {
				Long productId = item.getProduct().getId();
				Product product = products.findByIdForUpdate(productId)
					.orElseThrow(() -> new ProductNotFoundException(productId));
				product.setStockQuantity(product.getStockQuantity() + item.getQuantity());
			}
			products.flush();
		}

		order.setStatus(targetStatus);
		Order saved = orders.saveAndFlush(order);
		auditLogs.record(
			"ORDER_STATUS_CHANGED",
			"ORDER",
			saved.getId(),
			"Changed order #" + saved.getId() + " status from " + current + " to " + targetStatus
		);
		notifications.notifyOrderUpdated(saved.getId(), saved.getBuyerEmail(), targetStatus);
		return OrderView.from(saved);
	}

	private static boolean isValidTransition(OrderStatus from, OrderStatus to) {
		return switch (from) {
			case PENDING -> to == OrderStatus.APPROVED || to == OrderStatus.CANCELLED;
			case APPROVED -> to == OrderStatus.SHIPPED || to == OrderStatus.CANCELLED;
			case SHIPPED, CANCELLED -> false;
		};
	}
}
