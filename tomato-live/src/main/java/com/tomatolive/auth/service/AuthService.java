package com.tomatolive.auth.service;

import com.tomatolive.auth.dto.LoginRequest;
import com.tomatolive.auth.dto.LoginResponse;
import com.tomatolive.auth.dto.RegisterRequest;
import com.tomatolive.auth.dto.UserResponse;
import com.tomatolive.auth.entity.User;
import com.tomatolive.auth.entity.UserRole;
import com.tomatolive.auth.exception.AdminRegistrationForbiddenException;
import com.tomatolive.auth.exception.AdminRegistrationUnauthorizedException;
import com.tomatolive.auth.exception.DuplicateEmailException;
import com.tomatolive.auth.exception.InvalidCredentialsException;
import com.tomatolive.auth.exception.PasswordPolicyException;
import com.tomatolive.auth.repository.UserRepository;
import jakarta.persistence.EntityManager;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

@Service
public class AuthService {
	private static final int BCRYPT_MAX_PASSWORD_BYTES = 72;
	private static final int ADMIN_REGISTRATION_LOCK = 1_462_307_419;

	private final UserRepository userRepository;
	private final PasswordEncoder passwordEncoder;
	private final AuthenticationManager authenticationManager;
	private final JwtTokenService jwtTokenService;
	private final EntityManager entityManager;
	private final String adminRegistrationSecret;

	public AuthService(
			UserRepository userRepository,
			PasswordEncoder passwordEncoder,
			AuthenticationManager authenticationManager,
			JwtTokenService jwtTokenService,
			EntityManager entityManager,
			@Value("${ADMIN_REGISTRATION_SECRET:}") String adminRegistrationSecret) {
		this.userRepository = userRepository;
		this.passwordEncoder = passwordEncoder;
		this.authenticationManager = authenticationManager;
		this.jwtTokenService = jwtTokenService;
		this.entityManager = entityManager;
		this.adminRegistrationSecret = adminRegistrationSecret;
	}

	@Transactional
	public UserResponse register(RegisterRequest request) {
		String email = request.email().trim();
		if (request.role() == UserRole.ADMIN) {
			throw new AdminRegistrationForbiddenException();
		}
		return createUser(email, request.password(), request.role());
	}

	@Transactional
	public UserResponse registerAdmin(RegisterRequest request, String providedSecret) {
		if (!isValidAdminRegistrationSecret(providedSecret)) {
			throw new AdminRegistrationUnauthorizedException();
		}
		if (request.role() != UserRole.ADMIN) {
			throw new AdminRegistrationForbiddenException();
		}

		entityManager.createNativeQuery("select pg_advisory_xact_lock(:lockId)")
				.setParameter("lockId", ADMIN_REGISTRATION_LOCK)
				.getSingleResult();
		if (userRepository.existsByRole(UserRole.ADMIN)) {
			throw new AdminRegistrationForbiddenException();
		}

		return createUser(request.email().trim(), request.password(), UserRole.ADMIN);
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

	private UserResponse createUser(String email, String password, UserRole role) {
		if (password.getBytes(StandardCharsets.UTF_8).length > BCRYPT_MAX_PASSWORD_BYTES) {
			throw new PasswordPolicyException();
		}
		if (userRepository.existsByEmail(email)) {
			throw new DuplicateEmailException();
		}

		User user = new User();
		user.setEmail(email);
		user.setPasswordHash(passwordEncoder.encode(password));
		user.setRole(role);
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

	private boolean isValidAdminRegistrationSecret(String providedSecret) {
		if (adminRegistrationSecret == null || adminRegistrationSecret.isBlank() || providedSecret == null) {
			return false;
		}
		return MessageDigest.isEqual(
				adminRegistrationSecret.getBytes(StandardCharsets.UTF_8),
				providedSecret.getBytes(StandardCharsets.UTF_8));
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
