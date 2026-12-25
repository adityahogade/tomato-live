package com.tomatolive.tracking;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;
import java.util.Objects;

@ConfigurationProperties(prefix = "app.tracking")
public record TrackingProperties(
		@DefaultValue("15s") Duration heartbeatInterval,
		@DefaultValue("30m") Duration connectionTimeout) {

	public TrackingProperties {
		Objects.requireNonNull(heartbeatInterval, "heartbeatInterval is required.");
		Objects.requireNonNull(connectionTimeout, "connectionTimeout is required.");
		if (heartbeatInterval.isZero() || heartbeatInterval.isNegative()) {
			throw new IllegalArgumentException("app.tracking.heartbeat-interval must be positive.");
		}
		if (connectionTimeout.isZero() || connectionTimeout.isNegative()) {
			throw new IllegalArgumentException("app.tracking.connection-timeout must be positive.");
		}
	}
}
