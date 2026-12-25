package com.tomatolive.rider.controller;

import com.tomatolive.auth.dto.ApiErrorResponse;
import com.tomatolive.dispatch.exception.DispatchOfferException;
import com.tomatolive.dispatch.exception.RiderOfferForbiddenException;
import com.tomatolive.rider.dto.RiderOfferAcceptanceResponse;
import com.tomatolive.rider.dto.RiderOfferResponse;
import com.tomatolive.rider.exception.RiderNotFoundException;
import com.tomatolive.rider.service.RiderOfferService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/riders")
@RequiredArgsConstructor
public class RiderOfferController {
	private final RiderOfferService riderOfferService;

	@GetMapping("/{id}/offers")
	public RiderOfferResponse getOffers(
			@PathVariable UUID id,
			@AuthenticationPrincipal Jwt jwt) {
		return riderOfferService.getOffers(id, UUID.fromString(jwt.getSubject()));
	}

	@PostMapping("/{id}/offers/{offerId}/accept")
	public RiderOfferAcceptanceResponse acceptOffer(
			@PathVariable UUID id,
			@PathVariable UUID offerId,
			@AuthenticationPrincipal Jwt jwt) {
		return riderOfferService.acceptOffer(id, offerId, UUID.fromString(jwt.getSubject()));
	}

	@ExceptionHandler(RiderOfferForbiddenException.class)
	public ResponseEntity<ApiErrorResponse> forbidden() {
		return error(HttpStatus.FORBIDDEN, "You can only access your own rider offers.");
	}

	@ExceptionHandler(RiderNotFoundException.class)
	public ResponseEntity<ApiErrorResponse> riderNotFound() {
		return error(HttpStatus.NOT_FOUND, "Rider not found.");
	}

	@ExceptionHandler(DispatchOfferException.class)
	public ResponseEntity<ApiErrorResponse> dispatchOffer(DispatchOfferException exception) {
		HttpStatus status = switch (exception.error()) {
			case NOT_FOUND -> HttpStatus.NOT_FOUND;
			case FORBIDDEN -> HttpStatus.FORBIDDEN;
			case ALREADY_ACCEPTED, EXPIRED, ORDER_NOT_READY, ORDER_ALREADY_ASSIGNED,
					RIDER_INACTIVE_OR_UNAVAILABLE, CAPACITY_FULL, CONFLICT ->
					HttpStatus.CONFLICT;
		};
		return error(status, exception.error().message());
	}

	private ResponseEntity<ApiErrorResponse> error(HttpStatus status, String message) {
		return ResponseEntity.status(status).body(new ApiErrorResponse(message));
	}
}
