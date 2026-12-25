package com.tomatolive.evaluation.exception;

import org.springframework.http.HttpStatus;

public class EvaluationActorsException extends RuntimeException {
	private final HttpStatus status;

	public EvaluationActorsException(HttpStatus status, String message) {
		super(message);
		this.status = status;
	}

	public HttpStatus status() {
		return status;
	}
}
