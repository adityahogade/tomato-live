package com.tomatolive.tracking;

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
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(
		controllers = OrderTrackingController.class,
		properties = {
				"app.security.jwt.secret=tracking-mvc-test-secret-with-at-least-32-bytes",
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
class OrderTrackingControllerSecurityTests {
	@Autowired
	private MockMvc mockMvc;
	@Autowired
	private JwtEncoder jwtEncoder;
	@MockitoBean
	private UserRepository userRepository;
	@MockitoBean
	private OrderTrackingService orderTrackingService;

	@Test
	void rejectsUnauthenticatedTrackingRequests() throws Exception {
		mockMvc.perform(get("/api/orders/{id}/track", UUID.randomUUID()))
				.andExpect(status().isUnauthorized());
	}

	@Test
	void connectsAuthorizedCustomerToSseStream() throws Exception {
		User customer = user(UserRole.CUSTOMER);
		UUID orderId = UUID.randomUUID();
		when(userRepository.findById(customer.getId())).thenReturn(Optional.of(customer));
		when(orderTrackingService.openStream(orderId, customer.getId(), UserRole.CUSTOMER))
				.thenReturn(new SseEmitter(60_000L));

		mockMvc.perform(get("/api/orders/{id}/track", orderId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token(customer)))
				.andExpect(status().isOk())
				.andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_EVENT_STREAM))
				.andExpect(request().asyncStarted());

		verify(orderTrackingService).openStream(orderId, customer.getId(), UserRole.CUSTOMER);
	}

	@Test
	void returnsForbiddenForAnUnrelatedCustomer() throws Exception {
		User customer = user(UserRole.CUSTOMER);
		UUID orderId = UUID.randomUUID();
		when(userRepository.findById(customer.getId())).thenReturn(Optional.of(customer));
		when(orderTrackingService.openStream(orderId, customer.getId(), UserRole.CUSTOMER))
				.thenThrow(new org.springframework.security.access.AccessDeniedException("Forbidden."));

		mockMvc.perform(get("/api/orders/{id}/track", orderId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token(customer)))
				.andExpect(status().isForbidden());
	}

	@Test
	void returnsNotFoundForMissingOrder() throws Exception {
		User customer = user(UserRole.CUSTOMER);
		UUID orderId = UUID.randomUUID();
		when(userRepository.findById(customer.getId())).thenReturn(Optional.of(customer));
		when(orderTrackingService.openStream(orderId, customer.getId(), UserRole.CUSTOMER))
				.thenThrow(new OrderNotFoundException());

		mockMvc.perform(get("/api/orders/{id}/track", orderId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token(customer)))
				.andExpect(status().isNotFound());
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
		user.setEmail(role.name().toLowerCase() + "-" + user.getId() + "@example.invalid");
		user.setRole(role);
		user.setActive(true);
		return user;
	}
}
