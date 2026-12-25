package com.tomatolive.rider.dto;

import java.util.UUID;

public record NearbyRider(UUID riderId, double distanceKm) {
}
