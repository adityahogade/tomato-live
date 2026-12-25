package com.tomatolive.support.service;

import com.tomatolive.dispatch.entity.Assignment;
import com.tomatolive.dispatch.repository.AssignmentRepository;
import com.tomatolive.auth.entity.User;
import com.tomatolive.order.dto.OrderResponse;
import com.tomatolive.order.entity.OrderEvent;
import com.tomatolive.order.entity.OrderStatus;
import com.tomatolive.order.repository.OrderEventRepository;
import com.tomatolive.payment.entity.Payment;
import com.tomatolive.payment.entity.PaymentStatus;
import com.tomatolive.payment.repository.PaymentRepository;
import com.tomatolive.rider.entity.Rider;
import com.tomatolive.rider.service.RiderCurrentLocation;
import com.tomatolive.rider.service.RiderGeoService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SupportToolServiceTests {
	@Mock private AssignmentRepository assignmentRepository;
	@Mock private OrderEventRepository orderEventRepository;
	@Mock private PaymentRepository paymentRepository;
	@Mock private RiderGeoService riderGeoService;

	private SupportToolService service;
	private UUID orderId;

	@BeforeEach
	void setUp() {
		service = new SupportToolService(
				assignmentRepository, orderEventRepository, paymentRepository, riderGeoService);
		orderId = UUID.randomUUID();
	}

	@Test
	void collectsPersistedStatusTimelineAndPaymentWithoutInferringDelay() {
		OffsetDateTime createdAt = OffsetDateTime.now().minusMinutes(5);
		OffsetDateTime updatedAt = OffsetDateTime.now();
		OrderEvent event = event("ORDER_STATUS_CHANGED", "PLACED", "ACCEPTED", Map.of());
		when(assignmentRepository.findByOrderIdAndReleasedAtIsNull(orderId)).thenReturn(Optional.empty());
		when(orderEventRepository.findByOrderIdOrderByCreatedAtAsc(orderId)).thenReturn(List.of(event));
		Payment payment = new Payment();
		payment.setAmount(new BigDecimal("500.00"));
		payment.setStatus(PaymentStatus.PENDING);
		when(paymentRepository.findByOrderId(orderId)).thenReturn(Optional.of(payment));

		SupportFacts facts = service.collectFacts(orderId,
				orderResponse(OrderStatus.ACCEPTED, createdAt, updatedAt));

		assertThat(facts.status()).isEqualTo(OrderStatus.ACCEPTED);
		assertThat(facts.createdAt()).isEqualTo(createdAt);
		assertThat(facts.updatedAt()).isEqualTo(updatedAt);
		assertThat(facts.timeline()).singleElement()
				.satisfies(entry -> {
					assertThat(entry.eventType()).isEqualTo("ORDER_STATUS_CHANGED");
					assertThat(entry.toStatus()).isEqualTo("ACCEPTED");
				});
		assertThat(facts.payment().status()).isEqualTo("PENDING");
		assertThat(facts.payment().amount()).isEqualByComparingTo("500.00");
		assertThat(facts.delayReason()).isEqualTo(SupportFacts.DelayReason.UNKNOWN);
	}

	@Test
	void returnsOnlyFreshLocationForAnAvailableAssignedRider() {
		Assignment assignment = new Assignment();
		Rider rider = new Rider();
		rider.setId(UUID.randomUUID());
		rider.setAvailable(true);
		User riderUser = new User();
		riderUser.setActive(true);
		rider.setUser(riderUser);
		assignment.setRider(rider);
		when(assignmentRepository.findByOrderIdAndReleasedAtIsNull(orderId))
				.thenReturn(Optional.of(assignment));
		RiderCurrentLocation location = new RiderCurrentLocation(
				18.123, 74.123, Instant.now());
		when(riderGeoService.findCurrentLocation(rider.getId())).thenReturn(Optional.of(location));

		SupportToolService.RiderFact facts = service.getRiderLocation(orderId);

		assertThat(facts.assigned()).isTrue();
		assertThat(facts.available()).isTrue();
		assertThat(facts.location()).isEqualTo(location);
	}

	@Test
	void unavailableRiderOrStaleLocationNeverYieldsCoordinates() {
		Assignment assignment = new Assignment();
		Rider rider = new Rider();
		rider.setId(UUID.randomUUID());
		rider.setAvailable(false);
		User riderUser = new User();
		riderUser.setActive(true);
		rider.setUser(riderUser);
		assignment.setRider(rider);
		when(assignmentRepository.findByOrderIdAndReleasedAtIsNull(orderId))
				.thenReturn(Optional.of(assignment));

		assertThat(service.getRiderLocation(orderId))
				.satisfies(facts -> {
					assertThat(facts.assigned()).isTrue();
					assertThat(facts.available()).isFalse();
					assertThat(facts.location()).isNull();
				});
		verify(riderGeoService, never()).findCurrentLocation(rider.getId());

		rider.setAvailable(true);
		when(riderGeoService.findCurrentLocation(rider.getId())).thenReturn(Optional.empty());
		assertThat(service.getRiderLocation(orderId).location()).isNull();
	}

	@Test
	void reportsNoAssignmentAndNoPaymentAsUnavailableFacts() {
		when(assignmentRepository.findByOrderIdAndReleasedAtIsNull(orderId)).thenReturn(Optional.empty());
		when(paymentRepository.findByOrderId(orderId)).thenReturn(Optional.empty());

		assertThat(service.getRiderLocation(orderId))
				.satisfies(facts -> {
					assertThat(facts.assigned()).isFalse();
					assertThat(facts.location()).isNull();
				});
		assertThat(service.getPaymentStatus(orderId)).isEmpty();
	}

	@Test
	void recognizesOnlyExplicitlyRecordedDelayReasons() {
		OrderEvent event = event(
				"ORDER_DELAY_RECORDED", null, null, Map.of("delayReason", "WEATHER_DELAY"));
		when(orderEventRepository.findByOrderIdOrderByCreatedAtAsc(orderId)).thenReturn(List.of(event));

		assertThat(service.getDelayReason(orderId))
				.isEqualTo(SupportFacts.DelayReason.WEATHER_DELAY);
	}

	private OrderEvent event(
			String type, String fromStatus, String toStatus, Map<String, Object> data) {
		OrderEvent event = new OrderEvent();
		event.setEventType(type);
		event.setFromStatus(fromStatus);
		event.setToStatus(toStatus);
		event.setCreatedAt(OffsetDateTime.now());
		event.setEventData(data);
		return event;
	}

	private OrderResponse orderResponse(
			OrderStatus status, OffsetDateTime createdAt, OffsetDateTime updatedAt) {
		return new OrderResponse(
				orderId, UUID.randomUUID(), UUID.randomUUID(), status,
				18.0, 74.0, BigDecimal.TEN, createdAt, updatedAt, List.of());
	}
}
