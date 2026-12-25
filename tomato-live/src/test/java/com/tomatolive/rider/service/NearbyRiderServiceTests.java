package com.tomatolive.rider.service;

import com.tomatolive.rider.repository.RiderRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class NearbyRiderServiceTests {
	@Mock
	private RiderGeoService riderGeoService;
	@Mock
	private RiderRepository riderRepository;

	@Test
	void returnsOnlyNearbyRidersAvailableWithinConfiguredRadius() {
		UUID availableId = UUID.randomUUID();
		UUID unavailableId = UUID.randomUUID();
		UUID capacityFullId = UUID.randomUUID();
		when(riderGeoService.findNearby(16.705, 74.2433, 7.5)).thenReturn(List.of(
				new GeoRiderLocation(availableId, 0.4),
				new GeoRiderLocation(unavailableId, 1.2),
				new GeoRiderLocation(capacityFullId, 2.1)));
		when(riderRepository.findAvailableRiderIds(List.of(
				availableId,
				unavailableId,
				capacityFullId))).thenReturn(List.of(availableId));
		NearbyRiderService service = new NearbyRiderService(
				riderGeoService,
				riderRepository,
				7.5);

		var nearby = service.findNearbyAvailableRiders(16.705, 74.2433);

		assertThat(nearby).containsExactly(
				new com.tomatolive.rider.dto.NearbyRider(availableId, 0.4));
		verify(riderGeoService).findNearby(16.705, 74.2433, 7.5);
		verify(riderRepository).findAvailableRiderIds(List.of(
				availableId,
				unavailableId,
				capacityFullId));
	}
}
