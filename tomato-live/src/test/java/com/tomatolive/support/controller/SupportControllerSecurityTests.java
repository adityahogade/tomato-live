package com.tomatolive.support.controller;

import com.tomatolive.auth.controller.AuthExceptionHandler;
import com.tomatolive.auth.entity.User;
import com.tomatolive.auth.entity.UserRole;
import com.tomatolive.auth.repository.UserRepository;
import com.tomatolive.auth.security.JwtConfiguration;
import com.tomatolive.auth.security.JwtUserAuthenticationConverter;
import com.tomatolive.auth.security.SecurityConfiguration;
import com.tomatolive.auth.service.DatabaseUserDetailsService;
import com.tomatolive.order.controller.OrderExceptionHandler;
import com.tomatolive.order.exception.OrderNotFoundException;
import com.tomatolive.support.dto.SupportAskResponse;
import com.tomatolive.support.service.SupportService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(
		controllers = SupportController.class,
		properties = {
				"app.security.jwt.secret=support-test-secret-with-at-least-32-bytes",
				"app.security.jwt.issuer=tomato-live",
				"app.security.jwt.expiration-seconds=900"
		})
@Import({
		SecurityConfiguration.class,
		JwtConfiguration.class,
		JwtUserAuthenticationConverter.class,
		DatabaseUserDetailsService.class,
		AuthExceptionHandler.class,
		OrderExceptionHandler.class
})
class SupportControllerSecurityTests {
	@Autowired private MockMvc mockMvc;
	@Autowired private JwtEncoder jwtEncoder;
	@MockitoBean private UserRepository userRepository;
	@MockitoBean private SupportService supportService;

	@Test
	void rejectsUnauthenticatedSupportRequests() throws Exception {
		mockMvc.perform(post("/api/support/ask")
						.contentType(MediaType.APPLICATION_JSON)
						.content(request(UUID.randomUUID(), "Where is my order?")))
				.andExpect(status().isUnauthorized());
	}

	@Test
	void permitsAuthenticatedCustomerAndReturnsSupportAnswer() throws Exception {
		User customer = user(UserRole.CUSTOMER);
		UUID orderId = UUID.randomUUID();
		when(userRepository.findById(customer.getId())).thenReturn(Optional.of(customer));
		when(supportService.answer(eq(customer.getId()), eq(UserRole.CUSTOMER), any()))
				.thenReturn(new SupportAskResponse("Your order's current status is PLACED."));

		mockMvc.perform(post("/api/support/ask")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token(customer))
						.contentType(MediaType.APPLICATION_JSON)
						.content(request(orderId, "What is my status?")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.answer").value(
						"Your order's current status is PLACED."));

		verify(supportService).answer(eq(customer.getId()), eq(UserRole.CUSTOMER), any());
	}

	@Test
	void permitsAdminAndRejectsRiderRole() throws Exception {
		User admin = user(UserRole.ADMIN);
		when(userRepository.findById(admin.getId())).thenReturn(Optional.of(admin));
		when(supportService.answer(eq(admin.getId()), eq(UserRole.ADMIN), any()))
				.thenReturn(new SupportAskResponse("Your order's current status is READY."));

		mockMvc.perform(post("/api/support/ask")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token(admin))
						.contentType(MediaType.APPLICATION_JSON)
						.content(request(UUID.randomUUID(), "What is my status?")))
				.andExpect(status().isOk());

		User rider = user(UserRole.RIDER);
		when(userRepository.findById(rider.getId())).thenReturn(Optional.of(rider));
		mockMvc.perform(post("/api/support/ask")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token(rider))
						.contentType(MediaType.APPLICATION_JSON)
						.content(request(UUID.randomUUID(), "Where is my order?")))
				.andExpect(status().isForbidden());
	}

	@Test
	void mapsUnknownOrUnauthorizedOrderToNotFound() throws Exception {
		User customer = user(UserRole.CUSTOMER);
		when(userRepository.findById(customer.getId())).thenReturn(Optional.of(customer));
		when(supportService.answer(eq(customer.getId()), eq(UserRole.CUSTOMER), any()))
				.thenThrow(new OrderNotFoundException());

		mockMvc.perform(post("/api/support/ask")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token(customer))
						.contentType(MediaType.APPLICATION_JSON)
						.content(request(UUID.randomUUID(), "Where is my order?")))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.error").value(
						"The requested resource was not found."));
	}

	@Test
	void rejectsInvalidRequestBodies() throws Exception {
		User customer = user(UserRole.CUSTOMER);
		when(userRepository.findById(customer.getId())).thenReturn(Optional.of(customer));

		mockMvc.perform(post("/api/support/ask")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token(customer))
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"orderId\":null,\"question\":\" \"}"))
				.andExpect(status().isBadRequest());
	}

	private String request(UUID orderId, String question) {
		return "{\"orderId\":\"%s\",\"question\":\"%s\"}".formatted(orderId, question);
	}

	private String token(User user) {
		Instant now = Instant.now();
		JwtClaimsSet claims = JwtClaimsSet.builder()
				.issuer("tomato-live")
				.subject(user.getId().toString())
				.issuedAt(now)
				.expiresAt(now.plusSeconds(60))
				.claim("role", user.getRole().name())
				.build();
		return jwtEncoder.encode(JwtEncoderParameters.from(
				JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();
	}

	private User user(UserRole role) {
		User user = new User();
		user.setId(UUID.randomUUID());
		user.setEmail(role.name().toLowerCase() + "-" + user.getId() + "@example.invalid");
		user.setRole(role);
		user.setActive(true);
		return user;
	}
}
