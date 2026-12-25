package com.tomatolive.rider.controller;

import com.tomatolive.auth.controller.AuthExceptionHandler;
import com.tomatolive.auth.entity.User;
import com.tomatolive.auth.entity.UserRole;
import com.tomatolive.auth.repository.UserRepository;
import com.tomatolive.auth.security.JwtConfiguration;
import com.tomatolive.auth.security.JwtUserAuthenticationConverter;
import com.tomatolive.auth.security.SecurityConfiguration;
import com.tomatolive.auth.service.DatabaseUserDetailsService;
import com.tomatolive.rider.dto.RiderLocationResponse;
import com.tomatolive.rider.exception.RiderLocationForbiddenException;
import com.tomatolive.rider.service.RiderLocationService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(
		controllers = RiderLocationController.class,
		properties = {
				"app.security.jwt.secret=rider-mvc-test-secret-with-at-least-32-bytes",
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
class RiderLocationControllerSecurityTests {
	@Autowired
	private MockMvc mockMvc;
	@Autowired
	private JwtEncoder jwtEncoder;
	@MockitoBean
	private UserRepository userRepository;
	@MockitoBean
	private RiderLocationService riderLocationService;

	@Test
	void acceptsValidLocationFromAuthenticatedRider() throws Exception {
		User rider = user(UserRole.RIDER);
		UUID riderId = UUID.randomUUID();
		when(userRepository.findById(rider.getId())).thenReturn(Optional.of(rider));
		when(riderLocationService.updateLocation(eq(riderId), eq(rider.getId()), any()))
				.thenReturn(new RiderLocationResponse(
						"Location updated successfully.",
						riderId,
						16.705,
						74.2433,
						Instant.parse("2026-12-23T00:00:00Z")));

		mockMvc.perform(post("/api/riders/{id}/location", riderId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token(rider))
						.contentType(MediaType.APPLICATION_JSON)
						.content(validRequest()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.message").value("Location updated successfully."))
				.andExpect(jsonPath("$.riderId").value(riderId.toString()))
				.andExpect(jsonPath("$.latitude").value(16.705));
	}

	@Test
	void rejectsInvalidLatitude() throws Exception {
		User rider = user(UserRole.RIDER);
		when(userRepository.findById(rider.getId())).thenReturn(Optional.of(rider));

		mockMvc.perform(post("/api/riders/{id}/location", UUID.randomUUID())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token(rider))
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"latitude\":90.1,\"longitude\":74.2433}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.error").value("Invalid location coordinates."));
	}

	@Test
	void rejectsInvalidLongitude() throws Exception {
		User rider = user(UserRole.RIDER);
		when(userRepository.findById(rider.getId())).thenReturn(Optional.of(rider));

		mockMvc.perform(post("/api/riders/{id}/location", UUID.randomUUID())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token(rider))
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"latitude\":16.705,\"longitude\":180.1}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.error").value("Invalid location coordinates."));
	}

	@Test
	void rejectsMissingCoordinates() throws Exception {
		User rider = user(UserRole.RIDER);
		when(userRepository.findById(rider.getId())).thenReturn(Optional.of(rider));

		mockMvc.perform(post("/api/riders/{id}/location", UUID.randomUUID())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token(rider))
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"latitude\":16.705}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.error").value("Invalid location coordinates."));
	}

	@Test
	void forbidsCustomersFromUpdatingRiderLocation() throws Exception {
		User customer = user(UserRole.CUSTOMER);
		when(userRepository.findById(customer.getId())).thenReturn(Optional.of(customer));

		mockMvc.perform(post("/api/riders/{id}/location", UUID.randomUUID())
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token(customer))
						.contentType(MediaType.APPLICATION_JSON)
						.content(validRequest()))
				.andExpect(status().isForbidden());
	}

	@Test
	void returnsForbiddenWhenRiderAttemptsToUpdateAnotherRider() throws Exception {
		User rider = user(UserRole.RIDER);
		UUID otherRiderId = UUID.randomUUID();
		when(userRepository.findById(rider.getId())).thenReturn(Optional.of(rider));
		when(riderLocationService.updateLocation(eq(otherRiderId), eq(rider.getId()), any()))
				.thenThrow(new RiderLocationForbiddenException());

		mockMvc.perform(post("/api/riders/{id}/location", otherRiderId)
						.header(HttpHeaders.AUTHORIZATION, "Bearer " + token(rider))
						.contentType(MediaType.APPLICATION_JSON)
						.content(validRequest()))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.error").value("You can only update your own rider location."));
	}

	private String validRequest() {
		return "{\"latitude\":16.705,\"longitude\":74.2433}";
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
