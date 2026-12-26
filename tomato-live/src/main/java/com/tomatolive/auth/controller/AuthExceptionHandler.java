package com.tomatolive.auth.controller;

import com.tomatolive.auth.dto.ApiErrorResponse;
import com.tomatolive.auth.exception.AdminRegistrationForbiddenException;
import com.tomatolive.auth.exception.AdminRegistrationUnauthorizedException;
import com.tomatolive.auth.exception.DuplicateEmailException;
import com.tomatolive.auth.exception.InvalidCredentialsException;
import com.tomatolive.auth.exception.PasswordPolicyException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MissingRequestHeaderException;

@RestControllerAdvice
public class AuthExceptionHandler {
	@ExceptionHandler(DuplicateEmailException.class)
	public ResponseEntity<ApiErrorResponse> duplicateEmail() {
		return response(HttpStatus.CONFLICT, "An account with this email already exists.");
	}

	@ExceptionHandler(AdminRegistrationForbiddenException.class)
	public ResponseEntity<ApiErrorResponse> adminRegistrationForbidden() {
		return response(HttpStatus.FORBIDDEN, "Administrator registration is not allowed.");
	}

	@ExceptionHandler(AdminRegistrationUnauthorizedException.class)
	public ResponseEntity<ApiErrorResponse> invalidAdminRegistrationSecret() {
		return response(HttpStatus.UNAUTHORIZED, "Invalid admin registration secret.");
	}

	@ExceptionHandler(InvalidCredentialsException.class)
	public ResponseEntity<ApiErrorResponse> invalidCredentials() {
		return response(HttpStatus.UNAUTHORIZED, "Invalid email or password.");
	}

	@ExceptionHandler(PasswordPolicyException.class)
	public ResponseEntity<ApiErrorResponse> invalidPassword() {
		return response(HttpStatus.BAD_REQUEST, "Password exceeds the supported length.");
	}

	@ExceptionHandler({
			MethodArgumentNotValidException.class,
			HttpMessageNotReadableException.class,
			MissingRequestHeaderException.class
	})
	public ResponseEntity<ApiErrorResponse> invalidRequest() {
		return response(HttpStatus.BAD_REQUEST, "Invalid request.");
	}

	@ExceptionHandler(AccessDeniedException.class)
	public ResponseEntity<ApiErrorResponse> accessDenied() {
		return response(HttpStatus.FORBIDDEN, "Forbidden.");
	}

	private ResponseEntity<ApiErrorResponse> response(HttpStatus status, String message) {
		return ResponseEntity.status(status).body(new ApiErrorResponse(message));
	}
}
