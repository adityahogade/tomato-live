package com.tomatolive.support.controller;

import com.tomatolive.auth.entity.UserRole;
import com.tomatolive.support.dto.SupportAskRequest;
import com.tomatolive.support.dto.SupportAskResponse;
import com.tomatolive.support.service.SupportService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/support")
@RequiredArgsConstructor
public class SupportController {
	private final SupportService supportService;

	@PostMapping(path = "/ask", consumes = MediaType.APPLICATION_JSON_VALUE,
			produces = MediaType.APPLICATION_JSON_VALUE)
	public SupportAskResponse ask(
			@AuthenticationPrincipal Jwt jwt,
			Authentication authentication,
			@Valid @RequestBody SupportAskRequest request) {
		UserRole role = authentication.getAuthorities().stream()
				.map(authority -> authority.getAuthority())
				.filter(authority -> authority.startsWith("ROLE_"))
				.map(authority -> authority.substring("ROLE_".length()))
				.map(UserRole::valueOf)
				.findFirst()
				.orElseThrow(() -> new org.springframework.security.access.AccessDeniedException(
						"Forbidden."));
		return supportService.answer(UUID.fromString(jwt.getSubject()), role, request);
	}
}
