package com.example.usercrud.order;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record OrderView(
	Long id,
	String buyerEmail,
	OrderStatus status,
	BigDecimal totalBrl,
	List<OrderItemView> items,
	Instant createdAt,
	Instant updatedAt
) {
	public static OrderView from(Order order) {
		List<OrderItemView> itemViews = order.getItems().stream()
			.map(OrderItemView::from)
			.toList();
		return new OrderView(
			order.getId(),
			order.getBuyerEmail(),
			order.getStatus(),
			order.getTotalBrl(),
			itemViews,
			order.getCreatedAt(),
			order.getUpdatedAt()
		);
	}
}
