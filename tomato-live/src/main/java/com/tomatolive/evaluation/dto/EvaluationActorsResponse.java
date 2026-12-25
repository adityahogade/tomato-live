package com.tomatolive.evaluation.dto;

import java.util.List;
import java.util.UUID;

public record EvaluationActorsResponse(
		List<RiderActor> riders,
		List<RestaurantActor> restaurants,
		List<CustomerActor> customers) {
	public EvaluationActorsResponse {
		riders = List.copyOf(riders);
		restaurants = List.copyOf(restaurants);
		customers = List.copyOf(customers);
	}

	public record RiderActor(UUID id, String token, int capacity) {
	}

	public record RestaurantActor(UUID id, String token) {
	}

	public record CustomerActor(UUID id, String token) {
	}
}
