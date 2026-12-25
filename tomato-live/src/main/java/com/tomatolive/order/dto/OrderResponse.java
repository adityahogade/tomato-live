package com.tomatolive.order.dto;

import com.tomatolive.order.entity.OrderStatus;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public record OrderResponse(
		UUID id,
		UUID customerId,
		UUID restaurantId,
		OrderStatus status,
		Double deliveryLatitude,
		Double deliveryLongitude,
		BigDecimal totalAmount,
		OffsetDateTime createdAt,
		OffsetDateTime updatedAt,
		List<OrderItemResponse> items) {
}
