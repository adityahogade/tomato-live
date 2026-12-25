package com.tomatolive.rider.controller;

import com.tomatolive.auth.dto.ApiErrorResponse;
import com.tomatolive.rider.dto.RiderLocationRequest;
import com.tomatolive.rider.dto.RiderLocationResponse;
import com.tomatolive.rider.exception.RiderLocationForbiddenException;
import com.tomatolive.rider.exception.RiderLocationUnavailableException;
import com.tomatolive.rider.exception.RiderNotFoundException;
import com.tomatolive.rider.service.RiderLocationService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/riders")
@RequiredArgsConstructor
public class RiderLocationController {
	private final RiderLocationService riderLocationService;

	@PostMapping("/{id}/location")
	public RiderLocationResponse updateLocation(
			@PathVariable UUID id,
			@AuthenticationPrincipal Jwt jwt,
			@Valid @RequestBody RiderLocationRequest request) {
		return riderLocationService.updateLocation(
				id,
				UUID.fromString(jwt.getSubject()),
				request);
	}

	@ExceptionHandler({MethodArgumentNotValidException.class, HttpMessageNotReadableException.class})
	public ResponseEntity<ApiErrorResponse> invalidCoordinates() {
		return error(HttpStatus.BAD_REQUEST, "Invalid location coordinates.");
	}

	@ExceptionHandler(RiderNotFoundException.class)
	public ResponseEntity<ApiErrorResponse> riderNotFound() {
		return error(HttpStatus.NOT_FOUND, "Rider not found.");
	}

	@ExceptionHandler(RiderLocationForbiddenException.class)
	public ResponseEntity<ApiErrorResponse> forbidden() {
		return error(HttpStatus.FORBIDDEN, "You can only update your own rider location.");
	}

	@ExceptionHandler(RiderLocationUnavailableException.class)
	public ResponseEntity<ApiErrorResponse> locationUnavailable() {
		return error(HttpStatus.SERVICE_UNAVAILABLE, "Rider location service is temporarily unavailable.");
	}

	private ResponseEntity<ApiErrorResponse> error(HttpStatus status, String message) {
		return ResponseEntity.status(status).body(new ApiErrorResponse(message));
	}
}
