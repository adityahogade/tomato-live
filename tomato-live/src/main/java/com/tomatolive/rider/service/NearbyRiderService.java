package com.tomatolive.rider.service;

import com.tomatolive.rider.dto.NearbyRider;
import com.tomatolive.rider.repository.RiderRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class NearbyRiderService {
	private final RiderGeoService riderGeoService;
	private final RiderRepository riderRepository;
	private final double nearbyRadiusKm;

	public NearbyRiderService(
			RiderGeoService riderGeoService,
			RiderRepository riderRepository,
			@Value("${app.rider-location.nearby-radius-km:5}") double nearbyRadiusKm) {
		this.riderGeoService = riderGeoService;
		this.riderRepository = riderRepository;
		this.nearbyRadiusKm = nearbyRadiusKm;
	}

	public List<NearbyRider> findNearbyAvailableRiders(double latitude, double longitude) {
		if (!Double.isFinite(nearbyRadiusKm) || nearbyRadiusKm <= 0) {
			throw new IllegalStateException("app.rider-location.nearby-radius-km must be positive.");
		}

		List<GeoRiderLocation> nearbyLocations = riderGeoService.findNearby(
				latitude,
				longitude,
				nearbyRadiusKm);
		if (nearbyLocations.isEmpty()) {
			return List.of();
		}

		List<UUID> candidateIds = nearbyLocations.stream()
				.map(GeoRiderLocation::riderId)
				.toList();
		Set<UUID> availableRiderIds = riderRepository.findAvailableRiderIds(candidateIds)
				.stream()
				.collect(Collectors.toSet());
		return nearbyLocations.stream()
				.filter(location -> availableRiderIds.contains(location.riderId()))
				.map(location -> new NearbyRider(location.riderId(), location.distanceKm()))
				.toList();
	}
}
