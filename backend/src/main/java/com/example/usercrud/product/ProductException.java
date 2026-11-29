package com.example.usercrud.product;

public abstract sealed class ProductException extends RuntimeException
	permits ProductNotFoundException, DuplicateSkuException, InvalidProductImageException {

	protected ProductException(String message) {
		super(message);
	}
}
