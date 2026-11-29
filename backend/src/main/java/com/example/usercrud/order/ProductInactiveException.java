package com.example.usercrud.order;

public final class ProductInactiveException extends OrderException {
	public ProductInactiveException(String productName) {
		super("Product '" + productName + "' is inactive and cannot be ordered");
	}
}
