package com.tomatolive.dispatch.service;

import com.tomatolive.dispatch.config.DispatchProperties;
import com.tomatolive.dispatch.entity.DispatchOffer;
import com.tomatolive.dispatch.entity.DispatchOfferStatus;
import com.tomatolive.dispatch.repository.AssignmentRepository;
import com.tomatolive.dispatch.repository.DispatchOfferRepository;
import com.tomatolive.order.entity.CustomerOrder;
import com.tomatolive.order.entity.OrderStatus;
import com.tomatolive.order.repository.CustomerOrderRepository;
import com.tomatolive.restaurant.entity.Restaurant;
import com.tomatolive.rider.dto.NearbyRider;
import com.tomatolive.rider.entity.Rider;
import com.tomatolive.rider.repository.RiderRepository;
import com.tomatolive.rider.service.NearbyRiderService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static com.tomatolive.dispatch.service.DispatchService.DispatchOutcome;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DispatchServiceTests {
	@Mock
	private CustomerOrderRepository orderRepository;
	@Mock
	private AssignmentRepository assignmentRepository;
	@Mock
	private DispatchOfferRepository offerRepository;
	@Mock
	private RiderRepository riderRepository;
	@Mock
	private NearbyRiderService nearbyRiderService;

	private final UUID orderId = UUID.randomUUID();
	private final DispatchProperties properties = new DispatchProperties(
			Duration.ofSeconds(1),
			10,
			Duration.ofSeconds(30),
			Duration.ofSeconds(30),
			100,
			Duration.ofSeconds(1),
			100,
			5);
	private DispatchService service;
	private CustomerOrder order;

	@BeforeEach
	void setUp() {
		service = new DispatchService(
				orderRepository,
				assignmentRepository,
				offerRepository,
				riderRepository,
				nearbyRiderService,
				properties);
		order = order(OrderStatus.READY);
		when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
	}

	@Test
	void createsPendingOfferForNearestNearbyRiderWithConfiguredTimeout() {
		UUID nearestId = UUID.randomUUID();
		Rider nearest = rider(nearestId, 2);
		OffsetDateTime createdAt = OffsetDateTime.parse("2026-12-23T12:00:00Z");
		stubNoExistingAssignmentOrOffer();
		when(nearbyRiderService.findNearbyAvailableRiders(16.7, 74.2))
				.thenReturn(List.of(new NearbyRider(nearestId, 0.2)));
		when(riderRepository.getReferenceById(nearestId)).thenReturn(nearest);
		when(offerRepository.saveAndFlush(any(DispatchOffer.class))).thenAnswer(invocation -> {
			DispatchOffer offer = invocation.getArgument(0);
			offer.setId(UUID.randomUUID());
			offer.setCreatedAt(createdAt);
			return offer;
		});

		DispatchOutcome outcome = service.dispatchReadyOrder(orderId);

		ArgumentCaptor<DispatchOffer> offerCaptor = ArgumentCaptor.forClass(DispatchOffer.class);
		verify(offerRepository).saveAndFlush(offerCaptor.capture());
		assertThat(outcome).isEqualTo(DispatchOutcome.OFFER_CREATED);
		assertThat(offerCaptor.getValue().getRider()).isSameAs(nearest);
		assertThat(offerCaptor.getValue().getStatus()).isEqualTo(DispatchOfferStatus.PENDING);
		assertThat(offerCaptor.getValue().getCreatedAt()).isEqualTo(createdAt);
		assertThat(offerCaptor.getValue().getExpiresAt()).isEqualTo(createdAt.plusSeconds(30));
		verify(assignmentRepository, never()).save(any());
	}

	@Test
	void doesNotDispatchAnOrderThatIsNoLongerReady() {
		order.setStatus(OrderStatus.ACCEPTED);

		assertThat(service.dispatchReadyOrder(orderId)).isEqualTo(DispatchOutcome.ORDER_NOT_READY);

		verify(assignmentRepository, never()).findByOrderIdAndReleasedAtIsNull(any());
		verify(nearbyRiderService, never()).findNearbyAvailableRiders(anyDouble(), anyDouble());
		verify(offerRepository, never()).saveAndFlush(any(DispatchOffer.class));
	}

	@Test
	void skipsOrdersWithAnExistingAssignmentOrPendingOffer() {
		when(assignmentRepository.findByOrderIdAndReleasedAtIsNull(orderId))
				.thenReturn(Optional.of(new com.tomatolive.dispatch.entity.Assignment()));
		assertThat(service.dispatchReadyOrder(orderId))
				.isEqualTo(DispatchOutcome.ASSIGNMENT_ALREADY_EXISTS);
		verify(nearbyRiderService, never()).findNearbyAvailableRiders(anyDouble(), anyDouble());

		when(assignmentRepository.findByOrderIdAndReleasedAtIsNull(orderId))
				.thenReturn(Optional.empty());
		when(offerRepository.existsByOrderIdAndStatusAndExpiresAtAfter(
				eq(orderId), eq(DispatchOfferStatus.PENDING), any(OffsetDateTime.class)))
				.thenReturn(true);

		assertThat(service.dispatchReadyOrder(orderId))
				.isEqualTo(DispatchOutcome.PENDING_OFFER_ALREADY_EXISTS);
		verify(offerRepository, never()).saveAndFlush(any(DispatchOffer.class));
	}

	@Test
	void returnsNoEligibleRidersWithoutCreatingAnOffer() {
		stubNoExistingAssignmentOrOffer();
		when(nearbyRiderService.findNearbyAvailableRiders(16.7, 74.2)).thenReturn(List.of());

		assertThat(service.dispatchReadyOrder(orderId))
				.isEqualTo(DispatchOutcome.NO_ELIGIBLE_RIDERS);

		verify(offerRepository, never()).saveAndFlush(any(DispatchOffer.class));
	}

	@Test
	void propagatesNearbyLookupFailureBeforeCreatingAnOffer() {
		stubNoExistingAssignmentOrOffer();
		when(nearbyRiderService.findNearbyAvailableRiders(16.7, 74.2))
				.thenThrow(new IllegalStateException("Redis unavailable"));

		assertThatThrownBy(() -> service.dispatchReadyOrder(orderId))
				.isInstanceOf(IllegalStateException.class)
				.hasMessage("Redis unavailable");

		verify(offerRepository, never()).saveAndFlush(any(DispatchOffer.class));
	}

	@Test
	void treatsAnUnknownOrderAsAProcessingFailure() {
		when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.empty());

		assertThatThrownBy(() -> service.dispatchReadyOrder(orderId))
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining(orderId.toString());
	}

	private CustomerOrder order(OrderStatus status) {
		Restaurant restaurant = new Restaurant();
		restaurant.setLatitude(16.7);
		restaurant.setLongitude(74.2);
		CustomerOrder result = new CustomerOrder();
		result.setId(orderId);
		result.setRestaurant(restaurant);
		result.setStatus(status);
		return result;
	}

	private Rider rider(UUID id, int capacity) {
		Rider result = new Rider();
		result.setId(id);
		result.setCapacity(capacity);
		return result;
	}

	private void stubNoExistingAssignmentOrOffer() {
		when(assignmentRepository.findByOrderIdAndReleasedAtIsNull(orderId))
				.thenReturn(Optional.empty());
		when(offerRepository.existsByOrderIdAndStatusAndExpiresAtAfter(
				eq(orderId), eq(DispatchOfferStatus.PENDING), any(OffsetDateTime.class)))
				.thenReturn(false);
	}
}
