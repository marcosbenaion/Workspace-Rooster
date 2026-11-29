package com.example.usercrud.product;

import java.math.BigDecimal;
import java.time.Instant;

public record ProductView(
	Long id,
	String sku,
	String name,
	String description,
	String category,
	String brand,
	BigDecimal priceBrl,
	Integer stockQuantity,
	boolean active,
	String imageUrl,
	String createdBy,
	Instant createdAt,
	Instant updatedAt
) {

	public static ProductView from(Product product) {
		return new ProductView(
			product.getId(),
			product.getSku(),
			product.getName(),
			product.getDescription(),
			product.getCategory(),
			product.getBrand(),
			product.getPriceBrl(),
			product.getStockQuantity(),
			product.isActive(),
			product.getImageUrl(),
			product.getCreatedBy(),
			product.getCreatedAt(),
			product.getUpdatedAt()
		);
	}
}
