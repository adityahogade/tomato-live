package com.tomatolive.order.controller;

import com.tomatolive.auth.entity.UserRole;
import com.tomatolive.order.dto.CreateOrderRequest;
import com.tomatolive.order.dto.OrderResponse;
import com.tomatolive.order.dto.OrderStatusUpdateRequest;
import com.tomatolive.order.service.OrderService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/orders")
@RequiredArgsConstructor
public class OrderController {
	private final OrderService orderService;

	@PostMapping
	public ResponseEntity<OrderResponse> createOrder(
			@AuthenticationPrincipal Jwt jwt,
			@RequestHeader("Idempotency-Key") String idempotencyKey,
			@Valid @RequestBody CreateOrderRequest request) {
		OrderResponse response = orderService.createOrder(
				userId(jwt), idempotencyKey, request);
		return ResponseEntity.status(HttpStatus.CREATED).body(response);
	}

	@GetMapping("/{id}")
	public OrderResponse getOrder(
			@PathVariable UUID id,
			@AuthenticationPrincipal Jwt jwt,
			Authentication authentication) {
		return orderService.getOrder(id, userId(jwt), role(authentication));
	}

	@PostMapping("/{id}/status")
	public OrderResponse updateStatus(
			@PathVariable UUID id,
			@AuthenticationPrincipal Jwt jwt,
			Authentication authentication,
			@Valid @RequestBody OrderStatusUpdateRequest request) {
		return orderService.updateStatus(id, userId(jwt), role(authentication), request.status());
	}

	private UUID userId(Jwt jwt) {
		return UUID.fromString(jwt.getSubject());
	}

	private UserRole role(Authentication authentication) {
		return authentication.getAuthorities().stream()
				.map(GrantedAuthority::getAuthority)
				.filter(authority -> authority.startsWith("ROLE_"))
				.map(authority -> authority.substring("ROLE_".length()))
				.map(this::parseRole)
				.findFirst()
				.orElseThrow(() -> new AccessDeniedException("Forbidden."));
	}

	private UserRole parseRole(String role) {
		try {
			return UserRole.valueOf(role);
		} catch (IllegalArgumentException exception) {
			throw new AccessDeniedException("Forbidden.");
		}
	}
}
