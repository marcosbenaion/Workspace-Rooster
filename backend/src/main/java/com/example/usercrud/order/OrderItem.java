package com.example.usercrud.order;

import com.example.usercrud.product.Product;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;

@Entity
@Table(name = "order_items")
public class OrderItem {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "order_id", nullable = false)
	private Order order;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "product_id", nullable = false)
	private Product product;

	@NotBlank
	@Column(name = "product_name_snapshot", nullable = false, length = 160)
	private String productNameSnapshot;

	@NotNull
	@DecimalMin("0.00")
	@Column(name = "unit_price_brl_snapshot", nullable = false, precision = 12, scale = 2)
	private BigDecimal unitPriceBrlSnapshot;

	@NotNull
	@Min(1)
	@Column(name = "quantity", nullable = false)
	private Integer quantity;

	protected OrderItem() {
	}

	public OrderItem(
		Product product,
		String productNameSnapshot,
		BigDecimal unitPriceBrlSnapshot,
		Integer quantity
	) {
		this.product = product;
		this.productNameSnapshot = productNameSnapshot;
		this.unitPriceBrlSnapshot = unitPriceBrlSnapshot;
		this.quantity = quantity;
	}

	public Long getId() {
		return id;
	}

	public Order getOrder() {
		return order;
	}

	void setOrder(Order order) {
		this.order = order;
	}

	public Product getProduct() {
		return product;
	}

	public String getProductNameSnapshot() {
		return productNameSnapshot;
	}

	public BigDecimal getUnitPriceBrlSnapshot() {
		return unitPriceBrlSnapshot;
	}

	public Integer getQuantity() {
		return quantity;
	}
}
