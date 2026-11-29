package com.example.usercrud.order;

public final class OrderNotFoundException extends OrderException {
	public OrderNotFoundException(Long id) {
		super("Order " + id + " was not found");
	}
}
