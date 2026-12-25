package com.tomatolive.tracking;

import com.tomatolive.dispatch.repository.AssignmentRepository;
import com.tomatolive.rider.service.RiderTrackingPublisher;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RiderTrackingPublisherTests {
	@Mock
	private AssignmentRepository assignmentRepository;
	@Mock
	private ApplicationEventPublisher eventPublisher;

	@Test
	void publishesLatestValidatedCoordinatesForEachActiveOrder() {
		UUID riderId = UUID.randomUUID();
		UUID firstOrderId = UUID.randomUUID();
		UUID secondOrderId = UUID.randomUUID();
		Instant updatedAt = Instant.parse("2026-01-01T12:00:00Z");
		when(assignmentRepository.findActiveOrderIdsByRiderId(riderId))
				.thenReturn(List.of(firstOrderId, secondOrderId));

		new RiderTrackingPublisher(assignmentRepository, eventPublisher)
				.publishLocation(riderId, 18.123, 74.123, updatedAt);

		ArgumentCaptor<TrackingEvent> captor = ArgumentCaptor.forClass(TrackingEvent.class);
		verify(eventPublisher, org.mockito.Mockito.times(2)).publishEvent(captor.capture());
		assertThat(captor.getAllValues())
				.extracting(TrackingEvent::event)
				.containsOnly("RIDER_LOCATION");
		assertThat(captor.getAllValues())
				.extracting(TrackingEvent::order_id)
				.containsExactly(firstOrderId, secondOrderId);
		assertThat(captor.getAllValues())
				.allSatisfy(event -> {
					assertThat(event.timestamp()).isEqualTo(updatedAt);
					assertThat(event.data())
							.containsEntry("latitude", 18.123)
							.containsEntry("longitude", 74.123);
				});
	}
}
