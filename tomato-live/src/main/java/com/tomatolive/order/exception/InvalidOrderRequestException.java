package com.tomatolive.order.exception;

public class InvalidOrderRequestException extends RuntimeException {
	public InvalidOrderRequestException() {
		super("Invalid order request.");
	}
}
