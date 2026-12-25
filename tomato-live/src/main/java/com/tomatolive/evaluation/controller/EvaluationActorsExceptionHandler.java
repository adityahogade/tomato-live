package com.tomatolive.evaluation.controller;

import com.tomatolive.auth.dto.ApiErrorResponse;
import com.tomatolive.evaluation.exception.EvaluationActorsException;
import com.tomatolive.rider.exception.RiderLocationUnavailableException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class EvaluationActorsExceptionHandler {
	@ExceptionHandler(EvaluationActorsException.class)
	public ResponseEntity<ApiErrorResponse> handle(EvaluationActorsException exception) {
		return ResponseEntity.status(exception.status())
				.body(new ApiErrorResponse(exception.getMessage()));
	}

	@ExceptionHandler(RiderLocationUnavailableException.class)
	public ResponseEntity<ApiErrorResponse> redisUnavailable() {
		return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
				.body(new ApiErrorResponse("Evaluation actor provisioning is temporarily unavailable."));
	}
}
