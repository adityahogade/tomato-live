package com.tomatolive.auth.controller;

import com.tomatolive.auth.dto.LoginResponse;
import com.tomatolive.auth.dto.RegisterRequest;
import com.tomatolive.auth.dto.UserResponse;
import com.tomatolive.auth.entity.UserRole;
import com.tomatolive.auth.exception.AdminRegistrationUnauthorizedException;
import com.tomatolive.auth.exception.InvalidCredentialsException;
import com.tomatolive.auth.repository.UserRepository;
import com.tomatolive.auth.security.JwtConfiguration;
import com.tomatolive.auth.security.JwtUserAuthenticationConverter;
import com.tomatolive.auth.security.SecurityConfiguration;
import com.tomatolive.auth.service.AuthService;
import com.tomatolive.auth.service.DatabaseUserDetailsService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(
		controllers = AuthController.class,
		properties = {
				"app.security.jwt.secret=auth-controller-test-secret-at-least-32-bytes",
				"app.security.jwt.issuer=tomato-live",
				"app.security.jwt.expiration-seconds=900"
		})
@Import({
		SecurityConfiguration.class,
		JwtConfiguration.class,
		JwtUserAuthenticationConverter.class,
		DatabaseUserDetailsService.class,
		AuthExceptionHandler.class
})
class AuthControllerApiTests {
	@Autowired
	private MockMvc mockMvc;
	@MockitoBean
	private UserRepository userRepository;
	@MockitoBean
	private AuthService authService;

	@ParameterizedTest(name = "registers {0} through the public API")
	@EnumSource(value = UserRole.class, names = {"CUSTOMER", "RESTAURANT", "RIDER"})
	void registersCustomerRestaurantAndRider(UserRole role) throws Exception {
		UUID userId = UUID.randomUUID();
		String email = role.name().toLowerCase() + "@example.com";
		when(authService.register(any())).thenAnswer(invocation -> {
			RegisterRequest request = invocation.getArgument(0);
			return new UserResponse(userId, request.email(), request.role());
		});

		mockMvc.perform(post("/api/auth/register")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"email":"%s","password":"SensiblePass123","role":"%s"}
								""".formatted(email, role.name())))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.id").value(userId.toString()))
				.andExpect(jsonPath("$.email").value(email))
				.andExpect(jsonPath("$.role").value(role.name()));

		ArgumentCaptor<RegisterRequest> requestCaptor = ArgumentCaptor.forClass(RegisterRequest.class);
		verify(authService).register(requestCaptor.capture());
		assertThat(requestCaptor.getValue().role()).isEqualTo(role);
	}

	@Test
	void registersAdminThroughSecretProtectedEndpoint() throws Exception {
		UUID userId = UUID.randomUUID();
		String secret = "test-only-admin-registration-secret";
		when(authService.registerAdmin(any(), eq(secret)))
				.thenReturn(new UserResponse(userId, "admin@example.com", UserRole.ADMIN));

		mockMvc.perform(post("/api/auth/admin/register")
						.header("X-Admin-Registration-Secret", secret)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"email":"admin@example.com","password":"SensiblePass123","role":"ADMIN"}
								"""))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.id").value(userId.toString()))
				.andExpect(jsonPath("$.role").value("ADMIN"));

		verify(authService).registerAdmin(any(), eq(secret));
	}

	@Test
	void returnsUnauthorizedErrorFormatWhenAdminRegistrationSecretIsMissing() throws Exception {
		when(authService.registerAdmin(any(), eq(null)))
				.thenThrow(new AdminRegistrationUnauthorizedException());

		mockMvc.perform(post("/api/auth/admin/register")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"email":"admin@example.com","password":"SensiblePass123","role":"ADMIN"}
								"""))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.error").value("Invalid admin registration secret."));

		verify(authService).registerAdmin(any(), eq(null));
	}

	@Test
	void returnsUnauthorizedErrorFormatWhenAdminRegistrationSecretIsInvalid() throws Exception {
		when(authService.registerAdmin(any(), eq("invalid-secret")))
				.thenThrow(new AdminRegistrationUnauthorizedException());

		mockMvc.perform(post("/api/auth/admin/register")
						.header("X-Admin-Registration-Secret", "invalid-secret")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"email":"admin@example.com","password":"SensiblePass123","role":"ADMIN"}
								"""))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.error").value("Invalid admin registration secret."));

		verify(authService).registerAdmin(any(), eq("invalid-secret"));
	}

	@Test
	void logsInThroughThePublicApiAndReturnsBearerToken() throws Exception {
		UserResponse user = new UserResponse(
				UUID.randomUUID(),
				"customer@example.com",
				UserRole.CUSTOMER);
		when(authService.login(any()))
				.thenReturn(new LoginResponse("test-only-access-token", "Bearer", 900, user));

		mockMvc.perform(post("/api/auth/login")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"email":"customer@example.com","password":"SensiblePass123"}
								"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.accessToken").value("test-only-access-token"))
				.andExpect(jsonPath("$.tokenType").value("Bearer"))
				.andExpect(jsonPath("$.user.role").value("CUSTOMER"));

		verify(authService).login(any());
	}

	@Test
	void adminUsesExistingLoginEndpoint() throws Exception {
		UserResponse admin = new UserResponse(
				UUID.randomUUID(), "admin@example.com", UserRole.ADMIN);
		when(authService.login(any()))
				.thenReturn(new LoginResponse("admin-access-token", "Bearer", 900, admin));

		mockMvc.perform(post("/api/auth/login")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"email":"admin@example.com","password":"SensiblePass123"}
								"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.accessToken").value("admin-access-token"))
				.andExpect(jsonPath("$.user.role").value("ADMIN"));

		verify(authService).login(any());
	}

	@Test
	void returnsUnauthorizedForInvalidLogin() throws Exception {
		when(authService.login(any())).thenThrow(new InvalidCredentialsException());

		mockMvc.perform(post("/api/auth/login")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"email":"customer@example.com","password":"WrongPassword123"}
								"""))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.error").value("Invalid email or password."));
	}
}
