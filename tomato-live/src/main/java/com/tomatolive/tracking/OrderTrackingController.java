package com.tomatolive.tracking;

import com.tomatolive.auth.entity.UserRole;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.UUID;

@RestController
@RequestMapping("/api/orders")
@RequiredArgsConstructor
public class OrderTrackingController {
	private final OrderTrackingService orderTrackingService;

	@GetMapping(value = "/{id}/track", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
	public SseEmitter track(
			@PathVariable UUID id,
			@AuthenticationPrincipal Jwt jwt,
			Authentication authentication) {
		return orderTrackingService.openStream(
				id, UUID.fromString(jwt.getSubject()), role(authentication));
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
