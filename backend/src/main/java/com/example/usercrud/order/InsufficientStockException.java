package com.example.usercrud.order;

public final class InsufficientStockException extends OrderException {
	public InsufficientStockException(String productName, int requested, int available) {
		super("Insufficient stock for '" + productName + "': requested " + requested + ", available " + available);
	}
}
