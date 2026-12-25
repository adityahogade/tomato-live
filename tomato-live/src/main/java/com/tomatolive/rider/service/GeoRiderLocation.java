package com.tomatolive.rider.service;

import java.util.UUID;

public record GeoRiderLocation(UUID riderId, double distanceKm) {
}
