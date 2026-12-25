package com.tomatolive.order.exception;

public class OrderConflictException extends RuntimeException {
	public OrderConflictException(String message) {
		super(message);
	}
}
