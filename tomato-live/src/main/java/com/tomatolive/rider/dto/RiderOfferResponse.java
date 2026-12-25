package com.tomatolive.rider.dto;

import java.util.List;
import java.util.UUID;

public record RiderOfferResponse(List<RiderOfferItem> offers) {
	public record RiderOfferItem(UUID offer_id, UUID order_id) {
	}
}
