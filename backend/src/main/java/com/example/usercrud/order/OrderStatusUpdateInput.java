package com.example.usercrud.order;

import jakarta.validation.constraints.NotNull;

public record OrderStatusUpdateInput(
	@NotNull(message = "Status is required")
	OrderStatus status
) {
}
