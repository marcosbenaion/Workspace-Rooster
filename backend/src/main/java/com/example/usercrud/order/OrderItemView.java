package com.example.usercrud.order;

import java.math.BigDecimal;
import java.math.RoundingMode;

public record OrderItemView(
	Long id,
	Long productId,
	String productNameSnapshot,
	BigDecimal unitPriceBrlSnapshot,
	Integer quantity,
	BigDecimal lineTotalBrl
) {
	public static OrderItemView from(OrderItem item) {
		BigDecimal unitPrice = item.getUnitPriceBrlSnapshot().setScale(2, RoundingMode.HALF_UP);
		BigDecimal lineTotal = unitPrice
			.multiply(BigDecimal.valueOf(item.getQuantity()))
			.setScale(2, RoundingMode.HALF_UP);
		return new OrderItemView(
			item.getId(),
			item.getProduct().getId(),
			item.getProductNameSnapshot(),
			unitPrice,
			item.getQuantity(),
			lineTotal
		);
	}
}
