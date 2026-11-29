package com.example.usercrud.order;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import java.util.List;

public record OrderCreateInput(
	@NotEmpty(message = "Order must contain at least one item")
	List<@Valid OrderItemInput> items
) {
}
