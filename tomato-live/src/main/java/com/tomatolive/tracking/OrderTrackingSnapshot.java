package com.tomatolive.tracking;

import com.tomatolive.order.entity.OrderStatus;

import java.util.UUID;

public record OrderTrackingSnapshot(
		OrderStatus status,
		UUID assignmentId,
		UUID riderId) {
}
