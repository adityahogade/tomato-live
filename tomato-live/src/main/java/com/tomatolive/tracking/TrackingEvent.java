package com.tomatolive.tracking;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

public record TrackingEvent(String event, UUID order_id, Instant timestamp, Map<String, Object> data) {
	public static TrackingEvent create(String event, UUID orderId, Instant timestamp,
			Map<String, Object> data) {
		return new TrackingEvent(event, orderId, timestamp, Map.copyOf(data));
	}
}
