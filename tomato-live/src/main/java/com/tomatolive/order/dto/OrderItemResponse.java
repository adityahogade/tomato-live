package com.tomatolive.order.dto;

import java.math.BigDecimal;
import java.util.UUID;

public record OrderItemResponse(
		UUID id,
		String itemName,
		Integer quantity,
		BigDecimal unitPrice) {
}
