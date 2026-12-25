package com.tomatolive.payment.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;
import java.util.Objects;

@ConfigurationProperties(prefix = "app.payment.webhook")
public record PaymentWebhookProperties(
		String secret,
		@DefaultValue("5m") Duration tolerance) {

	public PaymentWebhookProperties {
		if (secret == null || secret.isBlank()) {
			throw new IllegalArgumentException("PAYMENT_WEBHOOK_SECRET must be configured.");
		}
		Objects.requireNonNull(tolerance, "Webhook timestamp tolerance is required.");
		if (tolerance.isZero() || tolerance.isNegative()) {
			throw new IllegalArgumentException("Webhook timestamp tolerance must be positive.");
		}
	}
}
