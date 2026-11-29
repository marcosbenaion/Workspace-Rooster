package com.example.usercrud.product;

public final class ProductNotFoundException extends ProductException {

	public ProductNotFoundException(Long id) {
		super("Product " + id + " was not found");
	}
}
