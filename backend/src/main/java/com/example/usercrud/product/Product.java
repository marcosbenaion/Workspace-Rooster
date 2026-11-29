package com.example.usercrud.product;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "products")
public class Product {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@NotBlank
	@Column(name = "sku", nullable = false, unique = true, length = 64)
	private String sku;

	@NotBlank
	@Column(name = "name", nullable = false, length = 160)
	private String name;

	@Column(name = "description", length = 1000)
	private String description;

	@NotBlank
	@Column(name = "category", nullable = false, length = 60)
	private String category;

	@Column(name = "brand", length = 120)
	private String brand;

	@NotNull
	@DecimalMin("0.00")
	@Column(name = "price_brl", nullable = false, precision = 12, scale = 2)
	private BigDecimal priceBrl;

	@NotNull
	@Min(0)
	@Column(name = "stock_quantity", nullable = false)
	private Integer stockQuantity;

	@Column(name = "active", nullable = false)
	private boolean active = true;

	@Column(name = "image_url", length = 500)
	private String imageUrl;

	@NotBlank
	@Column(name = "created_by", nullable = false, updatable = false, length = 255)
	private String createdBy;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	protected Product() {
	}

	public Product(
		String sku,
		String name,
		String description,
		String category,
		String brand,
		BigDecimal priceBrl,
		Integer stockQuantity,
		boolean active,
		String createdBy
	) {
		this.sku = sku;
		this.name = name;
		this.description = description;
		this.category = category;
		this.brand = brand;
		this.priceBrl = priceBrl;
		this.stockQuantity = stockQuantity;
		this.active = active;
		this.createdBy = createdBy;
	}

	@PrePersist
	void onCreate() {
		Instant now = Instant.now();
		if (createdAt == null) {
			createdAt = now;
		}
		updatedAt = now;
	}

	@PreUpdate
	void onUpdate() {
		updatedAt = Instant.now();
	}

	public Long getId() {
		return id;
	}

	public String getSku() {
		return sku;
	}

	public void setSku(String sku) {
		this.sku = sku;
	}

	public String getName() {
		return name;
	}

	public void setName(String name) {
		this.name = name;
	}

	public String getDescription() {
		return description;
	}

	public void setDescription(String description) {
		this.description = description;
	}

	public String getCategory() {
		return category;
	}

	public void setCategory(String category) {
		this.category = category;
	}

	public String getBrand() {
		return brand;
	}

	public void setBrand(String brand) {
		this.brand = brand;
	}

	public BigDecimal getPriceBrl() {
		return priceBrl;
	}

	public void setPriceBrl(BigDecimal priceBrl) {
		this.priceBrl = priceBrl;
	}

	public Integer getStockQuantity() {
		return stockQuantity;
	}

	public void setStockQuantity(Integer stockQuantity) {
		this.stockQuantity = stockQuantity;
	}

	public boolean isActive() {
		return active;
	}

	public void setActive(boolean active) {
		this.active = active;
	}

	public String getImageUrl() {
		return imageUrl;
	}

	public void setImageUrl(String imageUrl) {
		this.imageUrl = imageUrl;
	}

	public String getCreatedBy() {
		return createdBy;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

	public Instant getUpdatedAt() {
		return updatedAt;
	}
}
