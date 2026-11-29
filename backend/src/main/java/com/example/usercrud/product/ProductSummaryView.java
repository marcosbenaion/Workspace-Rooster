package com.example.usercrud.product;

import java.math.BigDecimal;

public record ProductSummaryView(
	long totalProducts,
	long activeProducts,
	long lowStockCount,
	BigDecimal totalInventoryValueBrl
) {
}
