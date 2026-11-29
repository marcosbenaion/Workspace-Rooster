package com.example.usercrud.order;

public abstract sealed class OrderException extends RuntimeException
	permits OrderNotFoundException, InsufficientStockException, ProductInactiveException, InvalidOrderTransitionException {

	protected OrderException(String message) {
		super(message);
	}
}
