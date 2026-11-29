package com.example.usercrud.product;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

public record ProductInput(
	@NotBlank(message = "SKU is required")
	@Size(max = 64, message = "SKU must be at most 64 characters")
	String sku,

	@NotBlank(message = "Product name is required")
	@Size(max = 160, message = "Product name must be at most 160 characters")
	String name,

	@Size(max = 1000, message = "Description must be at most 1000 characters")
	String description,

	@NotBlank(message = "Category is required")
	@Size(max = 60, message = "Category must be at most 60 characters")
	String category,

	@Size(max = 120, message = "Brand must be at most 120 characters")
	String brand,

	@NotNull(message = "Price (BRL) is required")
	@DecimalMin(value = "0.00", message = "Price (BRL) must be zero or greater")
	@Digits(integer = 10, fraction = 2, message = "Price (BRL) must have at most 2 decimal places")
	BigDecimal priceBrl,

	@NotNull(message = "Stock quantity is required")
	@Min(value = 0, message = "Stock quantity must be zero or greater")
	Integer stockQuantity,

	Boolean active,

	@Size(max = 500, message = "Image URL must be at most 500 characters")
	String imageUrl
) {
}
