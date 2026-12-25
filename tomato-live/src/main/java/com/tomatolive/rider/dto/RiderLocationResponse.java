package com.tomatolive.rider.dto;

import java.time.Instant;
import java.util.UUID;

public record RiderLocationResponse(
		String message,
		UUID riderId,
		Double latitude,
		Double longitude,
		Instant updatedAt) {
}
