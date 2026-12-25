package com.tomatolive.rider.service;

import java.time.Instant;

public record RiderCurrentLocation(double latitude, double longitude, Instant updatedAt) {
}
