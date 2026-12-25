package com.tomatolive.tracking;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

public class OrderTrackingEventFactory {
	private OrderTrackingEventFactory() {
	}

	public static TrackingEvent initialStatus(UUID orderId, OrderTrackingSnapshot snapshot) {
		Map<String, Object> data = new LinkedHashMap<>();
		data.put("status", snapshot.status().name());
		if (snapshot.assignmentId() != null) {
			data.put("assignmentId", snapshot.assignmentId());
			data.put("riderId", snapshot.riderId());
		}
		return TrackingEvent.create("ORDER_STATUS", orderId, Instant.now(), data);
	}
}
