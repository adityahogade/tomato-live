package com.tomatolive.support.service;

import com.tomatolive.order.entity.OrderStatus;
import com.tomatolive.rider.service.RiderCurrentLocation;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

public record SupportFacts(
		OrderStatus status,
		OffsetDateTime createdAt,
		OffsetDateTime updatedAt,
		boolean riderAssigned,
		Boolean riderAvailable,
		RiderCurrentLocation riderLocation,
		List<TimelineEntry> timeline,
		PaymentFact payment,
		DelayReason delayReason) {
	public SupportFacts {
		timeline = List.copyOf(timeline);
	}

	public record TimelineEntry(
			String eventType,
			String fromStatus,
			String toStatus,
			OffsetDateTime createdAt) {
	}

	public record PaymentFact(String status, BigDecimal amount) {
	}

	public enum DelayReason {
		RESTAURANT_PREPARATION_DELAY,
		RIDER_UNAVAILABLE,
		HIGH_DEMAND,
		TRAFFIC_DELAY,
		WEATHER_DELAY,
		UNKNOWN
	}
}
