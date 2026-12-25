package com.tomatolive.auth.service;

import com.tomatolive.auth.dto.LoginRequest;
import com.tomatolive.auth.dto.LoginResponse;
import com.tomatolive.auth.dto.RegisterRequest;
import com.tomatolive.auth.dto.UserResponse;
import com.tomatolive.auth.entity.User;
import com.tomatolive.auth.entity.UserRole;
import com.tomatolive.auth.exception.AdminRegistrationForbiddenException;
import com.tomatolive.auth.exception.DuplicateEmailException;
import com.tomatolive.auth.exception.InvalidCredentialsException;
import com.tomatolive.auth.exception.PasswordPolicyException;
import com.tomatolive.auth.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;

@Service
@RequiredArgsConstructor
public class AuthService {
	private static final int BCRYPT_MAX_PASSWORD_BYTES = 72;

	private final UserRepository userRepository;
	private final PasswordEncoder passwordEncoder;
	private final AuthenticationManager authenticationManager;
	private final JwtTokenService jwtTokenService;

	@Transactional
	public UserResponse register(RegisterRequest request) {
		String email = request.email().trim();
		if (request.role() == UserRole.ADMIN) {
			throw new AdminRegistrationForbiddenException();
		}
		if (request.password().getBytes(StandardCharsets.UTF_8).length > BCRYPT_MAX_PASSWORD_BYTES) {
			throw new PasswordPolicyException();
		}
		if (userRepository.existsByEmail(email)) {
			throw new DuplicateEmailException();
		}

		User user = new User();
		user.setEmail(email);
		user.setPasswordHash(passwordEncoder.encode(request.password()));
		user.setRole(request.role());
		user.setActive(true);
		try {
			return toUserResponse(userRepository.saveAndFlush(user));
		} catch (DataIntegrityViolationException exception) {
			if (isEmailConstraintViolation(exception)) {
				throw new DuplicateEmailException();
			}
			throw exception;
		}
	}

	@Transactional(readOnly = true)
	public LoginResponse login(LoginRequest request) {
		String email = request.email().trim();
		try {
			authenticationManager.authenticate(
					new UsernamePasswordAuthenticationToken(email, request.password()));
		} catch (AuthenticationException exception) {
			throw new InvalidCredentialsException();
		}

		User user = userRepository.findByEmail(email)
				.filter(account -> Boolean.TRUE.equals(account.getActive()))
				.orElseThrow(InvalidCredentialsException::new);
		JwtTokenService.IssuedAccessToken token = jwtTokenService.issue(user);
		return new LoginResponse(token.value(), "Bearer", token.expiresInSeconds(), toUserResponse(user));
	}

	private UserResponse toUserResponse(User user) {
		return new UserResponse(user.getId(), user.getEmail(), user.getRole());
	}

	private boolean isEmailConstraintViolation(Throwable exception) {
		for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
			if (cause instanceof ConstraintViolationException violation
					&& "users_email_key".equals(violation.getConstraintName())) {
				return true;
			}
		}
		return false;
	}
}
