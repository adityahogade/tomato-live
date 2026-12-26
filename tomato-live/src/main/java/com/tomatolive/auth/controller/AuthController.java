package com.tomatolive.auth.controller;

import com.tomatolive.auth.dto.LoginRequest;
import com.tomatolive.auth.dto.LoginResponse;
import com.tomatolive.auth.dto.RegisterRequest;
import com.tomatolive.auth.dto.UserResponse;
import com.tomatolive.auth.service.AuthService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {
	private final AuthService authService;

	@PostMapping("/register")
	public ResponseEntity<UserResponse> register(@Valid @RequestBody RegisterRequest request) {
		return ResponseEntity.status(HttpStatus.CREATED).body(authService.register(request));
	}

	@PostMapping("/admin/register")
	public ResponseEntity<UserResponse> registerAdmin(
			@Valid @RequestBody RegisterRequest request,
			@RequestHeader(name = "X-Admin-Registration-Secret", required = false) String registrationSecret) {
		return ResponseEntity.status(HttpStatus.CREATED)
				.body(authService.registerAdmin(request, registrationSecret));
	}

	@PostMapping("/login")
	public ResponseEntity<LoginResponse> login(@Valid @RequestBody LoginRequest request) {
		return ResponseEntity.ok(authService.login(request));
	}
}
