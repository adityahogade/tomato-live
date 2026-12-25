package com.tomatolive.payment.exception;

import org.springframework.http.HttpStatus;

public class PaymentWebhookException extends RuntimeException {
	private final HttpStatus status;

	public PaymentWebhookException(HttpStatus status, String message) {
		super(message);
		this.status = status;
	}

	public HttpStatus getStatus() {
		return status;
	}
}
