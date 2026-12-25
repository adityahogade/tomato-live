package com.tomatolive.rider.service;

import com.tomatolive.rider.dto.RiderLocationRequest;
import com.tomatolive.rider.dto.RiderLocationResponse;
import com.tomatolive.rider.entity.Rider;
import com.tomatolive.rider.exception.RiderLocationForbiddenException;
import com.tomatolive.rider.exception.RiderNotFoundException;
import com.tomatolive.rider.repository.RiderRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.UUID;

@Service
@RequiredArgsConstructor
public class RiderLocationService {
	private final RiderRepository riderRepository;
	private final RiderGeoService riderGeoService;
	private final RiderTrackingPublisher riderTrackingPublisher;

	public RiderLocationResponse updateLocation(
			UUID riderId,
			UUID authenticatedUserId,
			RiderLocationRequest request) {
		Rider requestedRider = riderRepository.findById(riderId)
				.orElseThrow(RiderNotFoundException::new);
		Rider authenticatedRider = riderRepository.findByUserId(authenticatedUserId)
				.orElseThrow(RiderNotFoundException::new);
		if (!requestedRider.getId().equals(authenticatedRider.getId())) {
			throw new RiderLocationForbiddenException();
		}

		var updatedAt = riderGeoService.updateLocation(
				authenticatedRider.getId(),
				request.latitude(),
				request.longitude());
		riderTrackingPublisher.publishLocation(
				authenticatedRider.getId(),
				request.latitude(),
				request.longitude(),
				updatedAt);
		return new RiderLocationResponse(
				"Location updated successfully.",
				authenticatedRider.getId(),
				request.latitude(),
				request.longitude(),
				updatedAt);
	}
}
