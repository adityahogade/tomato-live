package com.tomatolive.payment.controller;

import com.tomatolive.payment.dto.PaymentWebhookResponse;
import com.tomatolive.payment.service.PaymentWebhookService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/payments")
@RequiredArgsConstructor
public class PaymentWebhookController {
	private final PaymentWebhookService paymentWebhookService;

	@PostMapping(value = "/webhook", consumes = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<PaymentWebhookResponse> receive(
			@RequestHeader(name = "X-Signature", required = false) String signature,
			@RequestBody byte[] rawRequestBody) {
		return ResponseEntity.ok(paymentWebhookService.process(signature, rawRequestBody));
	}
}
