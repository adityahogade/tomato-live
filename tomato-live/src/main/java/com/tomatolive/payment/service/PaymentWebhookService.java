package com.tomatolive.payment.service;

import com.tomatolive.order.repository.CustomerOrderRepository;
import com.tomatolive.payment.dto.PaymentWebhookData;
import com.tomatolive.payment.dto.PaymentWebhookRequest;
import com.tomatolive.payment.dto.PaymentWebhookResponse;
import com.tomatolive.payment.entity.Payment;
import com.tomatolive.payment.entity.PaymentStatus;
import com.tomatolive.payment.exception.PaymentWebhookException;
import com.tomatolive.payment.repository.PaymentRepository;
import com.tomatolive.payment.repository.WebhookEventRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class PaymentWebhookService {
	private static final String PAYMENT_SUCCEEDED = "payment.succeeded";

	private final WebhookSignatureVerifier signatureVerifier;
	private final JsonMapper jsonMapper;
	private final CustomerOrderRepository orderRepository;
	private final PaymentRepository paymentRepository;
	private final WebhookEventRepository webhookEventRepository;

	@Transactional
	public PaymentWebhookResponse process(String signature, byte[] rawRequestBody) {
		signatureVerifier.verifyOrThrow(signature, rawRequestBody);
		PaymentWebhookRequest request = parse(rawRequestBody);
		validate(request);
		if (!PAYMENT_SUCCEEDED.equals(request.type())) {
			throw new PaymentWebhookException(
					HttpStatus.UNPROCESSABLE_ENTITY, "Unsupported payment webhook event.");
		}

		String payload = serializePayload(request);
		int inserted = webhookEventRepository.insertIfAbsent(
				request.id(), request.type(), payload);
		if (inserted == 0) {
			return new PaymentWebhookResponse("duplicate");
		}

		UUID orderId = request.data().order_id();
		orderRepository.findByIdForUpdate(orderId)
				.orElseThrow(() -> new PaymentWebhookException(
						HttpStatus.NOT_FOUND, "Order not found."));
		Payment payment = paymentRepository.findByOrderIdForUpdate(orderId)
				.orElseThrow(() -> new PaymentWebhookException(
						HttpStatus.NOT_FOUND, "Payment not found."));

		if (BigDecimal.valueOf(request.data().amount()).compareTo(payment.getAmount()) != 0) {
			throw new PaymentWebhookException(
					HttpStatus.CONFLICT, "Payment amount does not match the stored amount.");
		}
		if (payment.getStatus() != PaymentStatus.PENDING) {
			throw new PaymentWebhookException(
					HttpStatus.CONFLICT, "Payment is not in a payable state.");
		}

		payment.setStatus(PaymentStatus.SUCCEEDED);
		paymentRepository.saveAndFlush(payment);
		int processed = webhookEventRepository.markProcessed(
				request.id(), orderId, OffsetDateTime.now(ZoneOffset.UTC));
		if (processed != 1) {
			throw new IllegalStateException("Webhook event was not marked as processed.");
		}

		return new PaymentWebhookResponse("processed");
	}

	private PaymentWebhookRequest parse(byte[] rawRequestBody) {
		try {
			return jsonMapper.readValue(rawRequestBody, PaymentWebhookRequest.class);
		} catch (JacksonException exception) {
			throw new PaymentWebhookException(HttpStatus.BAD_REQUEST, "Invalid webhook body.");
		}
	}

	private void validate(PaymentWebhookRequest request) {
		if (request == null
				|| request.id() == null
				|| request.id().isBlank()
				|| request.type() == null
				|| request.type().isBlank()
				|| request.data() == null
				|| request.data().order_id() == null
				|| request.data().amount() == null
				|| request.data().amount() < 0) {
			throw new PaymentWebhookException(HttpStatus.BAD_REQUEST, "Invalid webhook body.");
		}
	}

	private String serializePayload(PaymentWebhookRequest request) {
		Map<String, Object> data = Map.of(
				"order_id", request.data().order_id().toString(),
				"amount", request.data().amount());
		try {
			return jsonMapper.writeValueAsString(Map.of(
					"id", request.id(),
					"type", request.type(),
					"data", data));
		} catch (JacksonException exception) {
			throw new IllegalStateException("Could not serialize a validated webhook event.", exception);
		}
	}
}
