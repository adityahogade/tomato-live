package com.tomatolive.auth.service;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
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
import jakarta.persistence.Query;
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
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.test.util.ReflectionTestUtils;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuthServiceTests {
	private static final String ADMIN_REGISTRATION_SECRET = "test-only-admin-registration-secret";

	@Mock
	private UserRepository userRepository;

	@Mock
	private EntityManager entityManager;

	@Mock
	private Query query;

	@Mock
	private AuthenticationManager authenticationManager;

	@Mock
	private JwtTokenService jwtTokenService;

	private PasswordEncoder passwordEncoder;
	private AuthService authService;

	@BeforeEach
	void setUp() {
		passwordEncoder = new BCryptPasswordEncoder(4);
		authService = new AuthService(
				userRepository,
				passwordEncoder,
				authenticationManager,
				jwtTokenService,
				entityManager,
				ADMIN_REGISTRATION_SECRET);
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
	void registersAdminWithValidSecretHashedPasswordAndActiveRole() {
		mockAdminRegistrationLock();
		when(userRepository.existsByRole(UserRole.ADMIN)).thenReturn(false);
		when(userRepository.existsByEmail("admin@example.com")).thenReturn(false);
		when(userRepository.saveAndFlush(any(User.class))).thenAnswer(invocation -> {
			User user = invocation.getArgument(0);
			user.setId(UUID.randomUUID());
			return user;
		});

		UserResponse response = authService.registerAdmin(
				new RegisterRequest("admin@example.com", "SensiblePass123", UserRole.ADMIN),
				ADMIN_REGISTRATION_SECRET);

		assertThat(response.role()).isEqualTo(UserRole.ADMIN);
		ArgumentCaptor<User> savedUser = ArgumentCaptor.forClass(User.class);
		verify(userRepository).saveAndFlush(savedUser.capture());
		assertThat(savedUser.getValue().getRole()).isEqualTo(UserRole.ADMIN);
		assertThat(savedUser.getValue().getActive()).isTrue();
		assertThat(passwordEncoder.matches("SensiblePass123", savedUser.getValue().getPasswordHash())).isTrue();
		verify(entityManager).createNativeQuery("select pg_advisory_xact_lock(:lockId)");
	}

	@Test
	void rejectsMissingOrInvalidAdminRegistrationSecretBeforeDatabaseAccess() {
		RegisterRequest request = new RegisterRequest(
				"admin@example.com", "SensiblePass123", UserRole.ADMIN);

		assertThatThrownBy(() -> authService.registerAdmin(request, null))
				.isInstanceOf(AdminRegistrationUnauthorizedException.class);
		assertThatThrownBy(() -> authService.registerAdmin(request, "incorrect-secret"))
				.isInstanceOf(AdminRegistrationUnauthorizedException.class);

		verifyNoInteractions(entityManager, userRepository);
	}

	@Test
	void rejectsSecondAdminRegistrationAfterAcquiringDatabaseLock() {
		mockAdminRegistrationLock();
		when(userRepository.existsByRole(UserRole.ADMIN)).thenReturn(true);

		assertThatThrownBy(() -> authService.registerAdmin(
				new RegisterRequest("another-admin@example.com", "SensiblePass123", UserRole.ADMIN),
				ADMIN_REGISTRATION_SECRET))
				.isInstanceOf(AdminRegistrationForbiddenException.class);

		verify(userRepository, never()).saveAndFlush(any(User.class));
		verify(userRepository, never()).existsByEmail(anyString());
	}

	@Test
	void rejectsDuplicateEmailDuringAdminRegistration() {
		mockAdminRegistrationLock();
		when(userRepository.existsByRole(UserRole.ADMIN)).thenReturn(false);
		when(userRepository.existsByEmail("existing@example.com")).thenReturn(true);

		assertThatThrownBy(() -> authService.registerAdmin(
				new RegisterRequest("existing@example.com", "SensiblePass123", UserRole.ADMIN),
				ADMIN_REGISTRATION_SECRET))
				.isInstanceOf(DuplicateEmailException.class);

		verify(userRepository, never()).saveAndFlush(any(User.class));
	}

	@Test
	void adminCanUseExistingLoginFlowAndReceiveAdminJwt() {
		User admin = user(UserRole.ADMIN, true);
		when(authenticationManager.authenticate(any(Authentication.class)))
				.thenReturn(new UsernamePasswordAuthenticationToken(admin.getEmail(), null, List.of()));
		when(userRepository.findByEmail(admin.getEmail())).thenReturn(Optional.of(admin));
		String jwtSecret = "auth-service-test-secret-with-at-least-32-bytes";
		SecretKey signingKey = new SecretKeySpec(
				jwtSecret.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
		JwtEncoder jwtEncoder = new NimbusJwtEncoder(new ImmutableSecret<>(signingKey));
		JwtTokenService actualJwtTokenService = new JwtTokenService(jwtEncoder);
		ReflectionTestUtils.setField(actualJwtTokenService, "issuer", "tomato-live");
		ReflectionTestUtils.setField(actualJwtTokenService, "expirationSeconds", 900L);
		AuthService loginService = new AuthService(
				userRepository,
				passwordEncoder,
				authenticationManager,
				actualJwtTokenService,
				entityManager,
				ADMIN_REGISTRATION_SECRET);

		LoginResponse response = loginService.login(new LoginRequest(admin.getEmail(), "SensiblePass123"));
		Jwt decoded = NimbusJwtDecoder.withSecretKey(signingKey)
				.macAlgorithm(MacAlgorithm.HS256)
				.build()
				.decode(response.accessToken());

		assertThat(response.tokenType()).isEqualTo("Bearer");
		assertThat(response.user().role()).isEqualTo(UserRole.ADMIN);
		assertThat(decoded.getClaimAsString("role")).isEqualTo("ADMIN");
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

	private void mockAdminRegistrationLock() {
		when(entityManager.createNativeQuery(anyString())).thenReturn(query);
		when(query.setParameter(anyString(), any())).thenReturn(query);
		when(query.getSingleResult()).thenReturn(1);
	}
}
