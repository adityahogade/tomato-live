package com.tomatolive.order.exception;

public class IdempotencyConflictException extends RuntimeException {
	public IdempotencyConflictException() {
		super("The idempotency key cannot be reused for this request.");
	}
}
