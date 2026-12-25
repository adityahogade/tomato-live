package com.tomatolive.auth.security;

import com.tomatolive.auth.entity.User;
import com.tomatolive.auth.entity.UserRole;
import com.tomatolive.auth.repository.UserRepository;
import com.tomatolive.auth.service.DatabaseUserDetailsService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(
		controllers = JwtAuthorizationTests.AdminProbeController.class,
		properties = {
				"app.security.jwt.secret=mvc-test-only-secret-with-at-least-32-bytes",
				"app.security.jwt.issuer=tomato-live",
				"app.security.jwt.expiration-seconds=900"
		})
@Import({
		SecurityConfiguration.class,
		JwtConfiguration.class,
		JwtUserAuthenticationConverter.class,
		DatabaseUserDetailsService.class,
		JwtAuthorizationTests.AdminProbeController.class
})
class JwtAuthorizationTests {
	private static final String JWT_SECRET = "mvc-test-only-secret-with-at-least-32-bytes";

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JwtEncoder jwtEncoder;

	@MockitoBean
	private UserRepository userRepository;

	@Test
	void requiresAuthenticationForProtectedRequests() throws Exception {
		mockMvc.perform(get("/api/admin/probe"))
				.andExpect(status().isUnauthorized());
	}

	@Test
	void rejectsAuthenticatedUsersWithoutRequiredRole() throws Exception {
		User customer = user(UserRole.CUSTOMER);
		when(userRepository.findById(customer.getId())).thenReturn(Optional.of(customer));

		mockMvc.perform(get("/api/admin/probe")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token(customer)))
				.andExpect(status().isForbidden());
	}

	@Test
	void permitsUsersWithRequiredRole() throws Exception {
		User admin = user(UserRole.ADMIN);
		when(userRepository.findById(admin.getId())).thenReturn(Optional.of(admin));

		mockMvc.perform(get("/api/admin/probe")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token(admin)))
				.andExpect(status().isOk());
	}

	private String token(User user) {
		Instant now = Instant.now();
		JwtClaimsSet claims = JwtClaimsSet.builder()
				.issuer("tomato-live")
				.subject(user.getId().toString())
				.issuedAt(now)
				.expiresAt(now.plusSeconds(60))
				.claim("email", user.getEmail())
				.claim("role", user.getRole().name())
				.build();
		return jwtEncoder.encode(JwtEncoderParameters.from(
				JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();
	}

	private User user(UserRole role) {
		User user = new User();
		user.setId(UUID.randomUUID());
		user.setEmail(role.name().toLowerCase() + "@example.com");
		user.setRole(role);
		user.setActive(true);
		return user;
	}

	@RestController
	public static class AdminProbeController {
		@GetMapping("/api/admin/probe")
		String probe() {
			return "ok";
		}
	}
}
