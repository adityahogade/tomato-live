package com.tomatolive.order.controller;

import com.tomatolive.auth.entity.User;
import com.tomatolive.auth.entity.UserRole;
import com.tomatolive.auth.repository.UserRepository;
import com.tomatolive.auth.controller.AuthExceptionHandler;
import com.tomatolive.auth.security.JwtConfiguration;
import com.tomatolive.auth.security.JwtUserAuthenticationConverter;
import com.tomatolive.auth.security.SecurityConfiguration;
import com.tomatolive.auth.service.DatabaseUserDetailsService;
import com.tomatolive.order.dto.OrderResponse;
import com.tomatolive.order.entity.OrderStatus;
import com.tomatolive.order.service.OrderService;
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

import java.math.BigDecimal;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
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
		controllers = OrderController.class,
		properties = {
				"app.security.jwt.secret=order-mvc-test-secret-with-at-least-32-bytes",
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
class OrderControllerSecurityTests {
	@Autowired
	private MockMvc mockMvc;
	@Autowired
	private JwtEncoder jwtEncoder;
	@MockitoBean
	private UserRepository userRepository;
	@MockitoBean
	private OrderService orderService;

	@Test
	void requiresAuthenticationForOrderCreation() throws Exception {
		mockMvc.perform(post("/api/orders")
						.contentType(MediaType.APPLICATION_JSON)
						.content(validRequest()))
				.andExpect(status().isUnauthorized());
	}

	@Test
	void restrictsOrderCreationToCustomers() throws Exception {
		User restaurantUser = user(UserRole.RESTAURANT);
		when(userRepository.findById(restaurantUser.getId())).thenReturn(Optional.of(restaurantUser));

		mockMvc.perform(post("/api/orders")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token(restaurantUser))
						.contentType(MediaType.APPLICATION_JSON)
						.content(validRequest()))
				.andExpect(status().isForbidden());
	}

	@Test
	void returnsBadRequestWhenIdempotencyHeaderIsMissing() throws Exception {
		User customer = user(UserRole.CUSTOMER);
		when(userRepository.findById(customer.getId())).thenReturn(Optional.of(customer));

		mockMvc.perform(post("/api/orders")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token(customer))
						.contentType(MediaType.APPLICATION_JSON)
						.content(validRequest()))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.error").value("Invalid request."));
	}

	@Test
	void createsOrderUsingAuthenticatedJwtSubject() throws Exception {
		User customer = user(UserRole.CUSTOMER);
		when(userRepository.findById(customer.getId())).thenReturn(Optional.of(customer));
		UUID restaurantId = UUID.randomUUID();
		OrderResponse response = new OrderResponse(
				UUID.randomUUID(),
				customer.getId(),
				restaurantId,
				OrderStatus.PLACED,
				16.705,
				74.2433,
				new BigDecimal("240.00"),
				OffsetDateTime.now(),
				OffsetDateTime.now(),
				List.of());
		when(orderService.createOrder(eq(customer.getId()), eq("request-1"), any()))
				.thenReturn(response);

		mockMvc.perform(post("/api/orders")
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token(customer))
						.header("Idempotency-Key", "request-1")
						.contentType(MediaType.APPLICATION_JSON)
						.content(validRequest()))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.customerId").value(customer.getId().toString()))
				.andExpect(jsonPath("$.totalAmount").value(240.0));

		verify(orderService).createOrder(eq(customer.getId()), eq("request-1"), any());
	}

	@Test
	void updatesOrderStatusUsingAuthenticatedRestaurantAndReturnsJson() throws Exception {
		User restaurant = user(UserRole.RESTAURANT);
		UUID orderId = UUID.randomUUID();
		UUID customerId = UUID.randomUUID();
		UUID restaurantId = UUID.randomUUID();
		when(userRepository.findById(restaurant.getId())).thenReturn(Optional.of(restaurant));
		when(orderService.updateStatus(
				eq(orderId),
				eq(restaurant.getId()),
				eq(UserRole.RESTAURANT),
				eq(OrderStatus.ACCEPTED)))
				.thenReturn(new OrderResponse(
						orderId,
						customerId,
						restaurantId,
						OrderStatus.ACCEPTED,
						16.705,
						74.2433,
						new BigDecimal("240.00"),
						OffsetDateTime.now(),
						OffsetDateTime.now(),
						List.of()));

		mockMvc.perform(post("/api/orders/{id}/status", orderId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token(restaurant))
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"status\":\"ACCEPTED\"}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.id").value(orderId.toString()))
				.andExpect(jsonPath("$.status").value("ACCEPTED"));

		verify(orderService).updateStatus(
				orderId,
				restaurant.getId(),
				UserRole.RESTAURANT,
				OrderStatus.ACCEPTED);
	}

	private String validRequest() {
		return """
				{
				  "restaurantId": "%s",
				  "deliveryLatitude": 16.705,
				  "deliveryLongitude": 74.2433,
				  "items": [{"itemName": "Veg Meal", "quantity": 2, "unitPrice": 120.00}]
				}
				""".formatted(UUID.randomUUID());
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
