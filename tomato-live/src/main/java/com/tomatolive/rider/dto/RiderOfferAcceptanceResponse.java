package com.tomatolive.rider.dto;

import java.util.UUID;

public record RiderOfferAcceptanceResponse(
		UUID assignmentId,
		UUID offerId,
		UUID orderId,
		UUID riderId) {
}
