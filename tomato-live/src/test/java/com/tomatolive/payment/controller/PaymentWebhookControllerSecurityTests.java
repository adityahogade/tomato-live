package com.tomatolive.payment.controller;

import com.tomatolive.auth.controller.AuthExceptionHandler;
import com.tomatolive.auth.repository.UserRepository;
import com.tomatolive.auth.security.JwtConfiguration;
import com.tomatolive.auth.security.JwtUserAuthenticationConverter;
import com.tomatolive.auth.security.SecurityConfiguration;
import com.tomatolive.auth.service.DatabaseUserDetailsService;
import com.tomatolive.order.controller.OrderController;
import com.tomatolive.order.controller.OrderExceptionHandler;
import com.tomatolive.order.service.OrderService;
import com.tomatolive.payment.dto.PaymentWebhookResponse;
import com.tomatolive.payment.exception.PaymentWebhookException;
import com.tomatolive.payment.service.PaymentWebhookService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = {PaymentWebhookController.class, OrderController.class})
@Import({
		SecurityConfiguration.class,
		JwtConfiguration.class,
		JwtUserAuthenticationConverter.class,
		DatabaseUserDetailsService.class,
		AuthExceptionHandler.class,
		OrderExceptionHandler.class,
		PaymentWebhookExceptionHandler.class
})
class PaymentWebhookControllerSecurityTests {
	private static final String TEST_JWT_SECRET = UUID.randomUUID().toString();

	@DynamicPropertySource
	static void configureJwt(DynamicPropertyRegistry registry) {
		registry.add("app.security.jwt.secret", () -> TEST_JWT_SECRET);
		registry.add("app.security.jwt.issuer", () -> "tomato-live-test");
		registry.add("app.security.jwt.expiration-seconds", () -> 900);
	}

	@Autowired
	private MockMvc mockMvc;
	@MockitoBean
	private UserRepository userRepository;
	@MockitoBean
	private OrderService orderService;
	@MockitoBean
	private PaymentWebhookService paymentWebhookService;

	@Test
	void permitsProviderWebhookWithoutJwtAndPassesSignatureAndRawBodyToProcessor() throws Exception {
		String body = """
				{"id":"evt_test_001","type":"payment.succeeded","data":{"order_id":"%s","amount":50000}}
				""".formatted(UUID.randomUUID());
		String signature = "t=" + Instant.now().getEpochSecond() + ",v1=" + "a".repeat(64);
		when(paymentWebhookService.process(eq(signature), any(byte[].class)))
				.thenReturn(new PaymentWebhookResponse("processed"));

		mockMvc.perform(post("/api/payments/webhook")
						.header("X-Signature", signature)
						.contentType(MediaType.APPLICATION_JSON)
						.content(body))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("processed"));

		var bodyCaptor = org.mockito.ArgumentCaptor.forClass(byte[].class);
		verify(paymentWebhookService).process(eq(signature), bodyCaptor.capture());
		org.assertj.core.api.Assertions.assertThat(new String(
				bodyCaptor.getValue(), StandardCharsets.UTF_8)).isEqualTo(body);
	}

	@Test
	void keepsOrderEndpointsProtectedWithoutJwt() throws Exception {
		mockMvc.perform(get("/api/orders/{id}", UUID.randomUUID()))
				.andExpect(status().isUnauthorized());
	}

	@Test
	void returnsConsistentUnauthorizedErrorForInvalidSignature() throws Exception {
		String body = "{\"id\":\"evt_test\",\"type\":\"payment.succeeded\","
				+ "\"data\":{\"order_id\":\"" + UUID.randomUUID() + "\",\"amount\":50000}}";
		String signature = "t=" + Instant.now().getEpochSecond() + ",v1=" + "b".repeat(64);
		when(paymentWebhookService.process(eq(signature), any(byte[].class)))
				.thenThrow(new PaymentWebhookException(HttpStatus.UNAUTHORIZED,
						"Invalid webhook signature."));

		mockMvc.perform(post("/api/payments/webhook")
						.header("X-Signature", signature)
						.contentType(MediaType.APPLICATION_JSON)
						.content(body))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.error").value("Invalid webhook signature."));
	}

	@Test
	void returnsUnauthorizedWhenSignatureHeaderIsMissing() throws Exception {
		String body = "{\"id\":\"evt_test\",\"type\":\"payment.succeeded\","
				+ "\"data\":{\"order_id\":\"" + UUID.randomUUID() + "\",\"amount\":50000}}";
		when(paymentWebhookService.process(isNull(), any(byte[].class)))
				.thenThrow(new PaymentWebhookException(HttpStatus.UNAUTHORIZED,
						"Invalid webhook signature."));

		mockMvc.perform(post("/api/payments/webhook")
						.contentType(MediaType.APPLICATION_JSON)
						.content(body))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.error").value("Invalid webhook signature."));
	}
}
