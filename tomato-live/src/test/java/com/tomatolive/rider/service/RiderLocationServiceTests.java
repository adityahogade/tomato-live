package com.tomatolive.rider.service;

import com.tomatolive.rider.dto.RiderLocationRequest;
import com.tomatolive.rider.entity.Rider;
import com.tomatolive.rider.exception.RiderLocationForbiddenException;
import com.tomatolive.rider.exception.RiderNotFoundException;
import com.tomatolive.rider.repository.RiderRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RiderLocationServiceTests {
	@Mock
	private RiderRepository riderRepository;
	@Mock
	private RiderGeoService riderGeoService;
	@Mock
	private RiderTrackingPublisher riderTrackingPublisher;
	@InjectMocks
	private RiderLocationService riderLocationService;

	@Test
	void updatesLocationInRedisAndReturnsSuccessResponse() {
		UUID userId = UUID.randomUUID();
		UUID riderId = UUID.randomUUID();
		Rider rider = rider(riderId);
		Instant updatedAt = Instant.parse("2026-12-23T00:00:00Z");
		when(riderRepository.findById(riderId)).thenReturn(Optional.of(rider));
		when(riderRepository.findByUserId(userId)).thenReturn(Optional.of(rider));
		when(riderGeoService.updateLocation(riderId, 16.705, 74.2433)).thenReturn(updatedAt);

		var response = riderLocationService.updateLocation(
				riderId,
				userId,
				new RiderLocationRequest(16.705, 74.2433));

		assertThat(response.riderId()).isEqualTo(riderId);
		assertThat(response.latitude()).isEqualTo(16.705);
		assertThat(response.longitude()).isEqualTo(74.2433);
		assertThat(response.updatedAt()).isEqualTo(updatedAt);
		verify(riderGeoService).updateLocation(riderId, 16.705, 74.2433);
		verify(riderTrackingPublisher).publishLocation(riderId, 16.705, 74.2433, updatedAt);
	}

	@Test
	void forbidsRiderFromUpdatingAnotherRidersLocation() {
		UUID userId = UUID.randomUUID();
		Rider target = rider(UUID.randomUUID());
		Rider authenticatedRider = rider(UUID.randomUUID());
		when(riderRepository.findById(target.getId())).thenReturn(Optional.of(target));
		when(riderRepository.findByUserId(userId)).thenReturn(Optional.of(authenticatedRider));

		assertThatThrownBy(() -> riderLocationService.updateLocation(
				target.getId(),
				userId,
				new RiderLocationRequest(16.705, 74.2433)))
				.isInstanceOf(RiderLocationForbiddenException.class);
		verify(riderGeoService, never()).updateLocation(
				org.mockito.ArgumentMatchers.any(),
				org.mockito.ArgumentMatchers.anyDouble(),
				org.mockito.ArgumentMatchers.anyDouble());
	}

	@Test
	void returnsNotFoundWhenRequestedRiderDoesNotExist() {
		UUID riderId = UUID.randomUUID();
		when(riderRepository.findById(riderId)).thenReturn(Optional.empty());

		assertThatThrownBy(() -> riderLocationService.updateLocation(
				riderId,
				UUID.randomUUID(),
				new RiderLocationRequest(16.705, 74.2433)))
				.isInstanceOf(RiderNotFoundException.class);
	}

	private Rider rider(UUID id) {
		Rider rider = new Rider();
		rider.setId(id);
		return rider;
	}
}
