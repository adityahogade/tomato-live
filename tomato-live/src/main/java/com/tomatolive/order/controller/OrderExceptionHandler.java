package com.tomatolive.order.controller;

import com.tomatolive.auth.dto.ApiErrorResponse;
import com.tomatolive.order.exception.IdempotencyConflictException;
import com.tomatolive.order.exception.InvalidOrderRequestException;
import com.tomatolive.order.exception.OrderConflictException;
import com.tomatolive.order.exception.OrderNotFoundException;
import com.tomatolive.order.exception.RestaurantNotFoundException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class OrderExceptionHandler {
	@ExceptionHandler({OrderNotFoundException.class, RestaurantNotFoundException.class})
	public ResponseEntity<ApiErrorResponse> notFound() {
		return response(HttpStatus.NOT_FOUND, "The requested resource was not found.");
	}

	@ExceptionHandler({OrderConflictException.class, IdempotencyConflictException.class})
	public ResponseEntity<ApiErrorResponse> conflict() {
		return response(HttpStatus.CONFLICT, "The request conflicts with the current resource state.");
	}

	@ExceptionHandler(InvalidOrderRequestException.class)
	public ResponseEntity<ApiErrorResponse> invalidRequest() {
		return response(HttpStatus.BAD_REQUEST, "Invalid request.");
	}

	private ResponseEntity<ApiErrorResponse> response(HttpStatus status, String message) {
		return ResponseEntity.status(status).body(new ApiErrorResponse(message));
	}
}
