package com.tomatolive.dispatch.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;
import java.util.Objects;

@ConfigurationProperties(prefix = "app.dispatch")
public record DispatchProperties(
		@DefaultValue("1s") Duration outboxPollInterval,
		@DefaultValue("25") int outboxBatchSize,
		@DefaultValue("30s") Duration offerTimeout,
		@DefaultValue("30s") Duration redispatchInterval,
		@DefaultValue("100") int redispatchBatchSize,
		@DefaultValue("1s") Duration offerExpirationInterval,
		@DefaultValue("100") int offerExpirationBatchSize,
		@DefaultValue("5") int unsupportedEventMaxAttempts) {

	public DispatchProperties {
		Objects.requireNonNull(outboxPollInterval, "outboxPollInterval is required.");
		Objects.requireNonNull(offerTimeout, "offerTimeout is required.");
		Objects.requireNonNull(redispatchInterval, "redispatchInterval is required.");
		Objects.requireNonNull(offerExpirationInterval, "offerExpirationInterval is required.");
		if (outboxPollInterval.isZero() || outboxPollInterval.isNegative()) {
			throw new IllegalArgumentException("app.dispatch.outbox-poll-interval must be positive.");
		}
		if (outboxBatchSize < 1) {
			throw new IllegalArgumentException("app.dispatch.outbox-batch-size must be positive.");
		}
		if (offerTimeout.isZero() || offerTimeout.isNegative()) {
			throw new IllegalArgumentException("app.dispatch.offer-timeout must be positive.");
		}
		if (redispatchInterval.isZero() || redispatchInterval.isNegative()) {
			throw new IllegalArgumentException("app.dispatch.redispatch-interval must be positive.");
		}
		if (redispatchBatchSize < 1) {
			throw new IllegalArgumentException("app.dispatch.redispatch-batch-size must be positive.");
		}
		if (offerExpirationInterval.isZero() || offerExpirationInterval.isNegative()) {
			throw new IllegalArgumentException("app.dispatch.offer-expiration-interval must be positive.");
		}
		if (offerExpirationBatchSize < 1) {
			throw new IllegalArgumentException("app.dispatch.offer-expiration-batch-size must be positive.");
		}
		if (unsupportedEventMaxAttempts < 1) {
			throw new IllegalArgumentException(
					"app.dispatch.unsupported-event-max-attempts must be positive.");
		}
	}

}
