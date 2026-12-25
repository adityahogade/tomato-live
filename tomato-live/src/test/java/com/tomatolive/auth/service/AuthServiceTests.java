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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuthServiceTests {
	@Mock
	private UserRepository userRepository;

	@Mock
	private AuthenticationManager authenticationManager;

	@Mock
	private JwtTokenService jwtTokenService;

	private PasswordEncoder passwordEncoder;
	private AuthService authService;

	@BeforeEach
	void setUp() {
		passwordEncoder = new BCryptPasswordEncoder(4);
		authService = new AuthService(userRepository, passwordEncoder, authenticationManager, jwtTokenService);
	}

	@ParameterizedTest(name = "registers a {0} account with a hashed password and safe response")
	@EnumSource(value = UserRole.class, names = {"CUSTOMER", "RESTAURANT", "RIDER"})
	void registersPublicRolesWithHashedPasswordAndSafeResponse(UserRole role) {
		when(userRepository.existsByEmail("customer@example.com")).thenReturn(false);
		when(userRepository.saveAndFlush(any(User.class))).thenAnswer(invocation -> {
			User user = invocation.getArgument(0);
			user.setId(UUID.randomUUID());
			return user;
		});

		UserResponse response = authService.register(
				new RegisterRequest("customer@example.com", "SensiblePass123", role));

		assertThat(response.email()).isEqualTo("customer@example.com");
		assertThat(response.role()).isEqualTo(role);
		assertThat(response.id()).isNotNull();
		ArgumentCaptor<User> savedUser = ArgumentCaptor.forClass(User.class);
		verify(userRepository).saveAndFlush(savedUser.capture());
		assertThat(savedUser.getValue().getPasswordHash()).isNotEqualTo("SensiblePass123");
		assertThat(passwordEncoder.matches("SensiblePass123", savedUser.getValue().getPasswordHash()))
				.isTrue();
	}

	@Test
	void rejectsDuplicateEmail() {
		when(userRepository.existsByEmail("customer@example.com")).thenReturn(true);

		assertThatThrownBy(() -> authService.register(
				new RegisterRequest("customer@example.com", "SensiblePass123", UserRole.CUSTOMER)))
				.isInstanceOf(DuplicateEmailException.class);
		verify(userRepository, never()).saveAndFlush(any(User.class));
	}

	@Test
	void rejectsPublicAdministratorRegistration() {
		assertThatThrownBy(() -> authService.register(
				new RegisterRequest("admin@example.com", "SensiblePass123", UserRole.ADMIN)))
				.isInstanceOf(AdminRegistrationForbiddenException.class);
		verify(userRepository, never()).saveAndFlush(any(User.class));
	}

	@Test
	void rejectsPasswordsExceedingBcryptByteLimit() {
		String password = "\u00e9".repeat(37);

		assertThatThrownBy(() -> authService.register(
				new RegisterRequest("customer@example.com", password, UserRole.CUSTOMER)))
				.isInstanceOf(PasswordPolicyException.class);
	}

	@Test
	void loginReturnsBearerTokenAndSafeUserDetails() {
		User user = user(UserRole.RESTAURANT, true);
		when(authenticationManager.authenticate(any(Authentication.class)))
				.thenReturn(new UsernamePasswordAuthenticationToken(
						user.getEmail(), null, List.of()));
		when(userRepository.findByEmail(user.getEmail())).thenReturn(Optional.of(user));
		when(jwtTokenService.issue(user))
				.thenReturn(new JwtTokenService.IssuedAccessToken("signed-token", 900));

		LoginResponse response = authService.login(
				new LoginRequest(user.getEmail(), "SensiblePass123"));

		assertThat(response.accessToken()).isEqualTo("signed-token");
		assertThat(response.tokenType()).isEqualTo("Bearer");
		assertThat(response.expiresIn()).isEqualTo(900);
		assertThat(response.user()).isEqualTo(new UserResponse(user.getId(), user.getEmail(), user.getRole()));
	}

	@Test
	void rejectsInvalidAndInactiveLoginAttemptsWithoutIssuingTokens() {
		when(authenticationManager.authenticate(any(Authentication.class)))
				.thenThrow(new BadCredentialsException("internal detail"));

		assertThatThrownBy(() -> authService.login(
				new LoginRequest("customer@example.com", "wrong-password")))
				.isInstanceOf(InvalidCredentialsException.class)
				.hasMessage("Invalid email or password.");

		when(authenticationManager.authenticate(any(Authentication.class)))
				.thenThrow(new DisabledException("internal detail"));
		assertThatThrownBy(() -> authService.login(
				new LoginRequest("inactive@example.com", "SensiblePass123")))
				.isInstanceOf(InvalidCredentialsException.class);
		verify(jwtTokenService, never()).issue(any(User.class));
	}

	private User user(UserRole role, boolean active) {
		User user = new User();
		user.setId(UUID.randomUUID());
		user.setEmail("restaurant@example.com");
		user.setPasswordHash(passwordEncoder.encode("SensiblePass123"));
		user.setRole(role);
		user.setActive(active);
		return user;
	}
}
