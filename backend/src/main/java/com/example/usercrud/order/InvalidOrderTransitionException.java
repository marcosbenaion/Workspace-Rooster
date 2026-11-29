package com.example.usercrud.order;

public final class InvalidOrderTransitionException extends OrderException {
	public InvalidOrderTransitionException(OrderStatus from, OrderStatus to) {
		super("Cannot transition order from " + from + " to " + to);
	}
}
