package com.tomatolive.payment.controller;

import com.tomatolive.auth.dto.ApiErrorResponse;
import com.tomatolive.payment.exception.PaymentWebhookException;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class PaymentWebhookExceptionHandler {
	@ExceptionHandler(PaymentWebhookException.class)
	public ResponseEntity<ApiErrorResponse> handle(PaymentWebhookException exception) {
		return ResponseEntity.status(exception.getStatus())
				.body(new ApiErrorResponse(exception.getMessage()));
	}
}
