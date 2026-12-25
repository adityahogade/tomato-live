package com.tomatolive.rider.service;

import com.tomatolive.dispatch.repository.AssignmentRepository;
import com.tomatolive.tracking.TrackingEvent;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class RiderTrackingPublisher {
	private final AssignmentRepository assignmentRepository;
	private final ApplicationEventPublisher eventPublisher;

	@Transactional(readOnly = true)
	public void publishLocation(UUID riderId, double latitude, double longitude, Instant timestamp) {
		for (UUID orderId : assignmentRepository.findActiveOrderIdsByRiderId(riderId)) {
			eventPublisher.publishEvent(TrackingEvent.create(
					"RIDER_LOCATION",
					orderId,
					timestamp,
					Map.of("latitude", latitude, "longitude", longitude)));
		}
	}
}
