package com.example.usercrud.product;

public final class DuplicateSkuException extends ProductException {

	public DuplicateSkuException(String sku) {
		super("A product with SKU '" + sku + "' already exists");
	}
}
