package com.tomatolive.support.service;

import com.tomatolive.dispatch.entity.Assignment;
import com.tomatolive.dispatch.repository.AssignmentRepository;
import com.tomatolive.order.dto.OrderResponse;
import com.tomatolive.order.entity.OrderEvent;
import com.tomatolive.order.repository.OrderEventRepository;
import com.tomatolive.payment.entity.Payment;
import com.tomatolive.payment.repository.PaymentRepository;
import com.tomatolive.rider.service.RiderCurrentLocation;
import com.tomatolive.rider.service.RiderGeoService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class SupportToolService {
	private final AssignmentRepository assignmentRepository;
	private final OrderEventRepository orderEventRepository;
	private final PaymentRepository paymentRepository;
	private final RiderGeoService riderGeoService;

	public SupportFacts collectFacts(UUID orderId, OrderResponse order) {
		RiderFact rider = getRiderLocation(orderId);
		List<SupportFacts.TimelineEntry> timeline = getOrderTimeline(orderId);
		return new SupportFacts(
				order.status(),
				order.createdAt(),
				order.updatedAt(),
				rider.assigned(),
				rider.available(),
				rider.location(),
				timeline,
				getPaymentStatus(orderId).orElse(null),
				getDelayReason(orderId));
	}

	public RiderFact getRiderLocation(UUID orderId) {
		Optional<Assignment> assignment = assignmentRepository.findByOrderIdAndReleasedAtIsNull(orderId);
		if (assignment.isEmpty()) {
			return new RiderFact(false, null, null);
		}
		var rider = assignment.get().getRider();
		boolean available = Boolean.TRUE.equals(rider.getAvailable())
				&& Boolean.TRUE.equals(rider.getUser().getActive());
		Optional<RiderCurrentLocation> location = available
				? riderGeoService.findCurrentLocation(rider.getId())
				: Optional.empty();
		return new RiderFact(true, available, location.orElse(null));
	}

	public List<SupportFacts.TimelineEntry> getOrderTimeline(UUID orderId) {
		return orderEventRepository.findByOrderIdOrderByCreatedAtAsc(orderId).stream()
				.map(this::toTimelineEntry)
				.toList();
	}

	public Optional<SupportFacts.PaymentFact> getPaymentStatus(UUID orderId) {
		return paymentRepository.findByOrderId(orderId)
				.map(this::toPaymentFact);
	}

	public SupportFacts.DelayReason getDelayReason(UUID orderId) {
		return orderEventRepository.findByOrderIdOrderByCreatedAtAsc(orderId).stream()
				.map(this::explicitDelayReason)
				.flatMap(Optional::stream)
				.reduce((previousReason, latestReason) -> latestReason)
				.orElse(SupportFacts.DelayReason.UNKNOWN);
	}

	private SupportFacts.TimelineEntry toTimelineEntry(OrderEvent event) {
		return new SupportFacts.TimelineEntry(
				event.getEventType(),
				event.getFromStatus(),
				event.getToStatus(),
				event.getCreatedAt());
	}

	private SupportFacts.PaymentFact toPaymentFact(Payment payment) {
		return new SupportFacts.PaymentFact(payment.getStatus().name(), payment.getAmount());
	}

	private Optional<SupportFacts.DelayReason> explicitDelayReason(OrderEvent event) {
		Object eventValue = event.getEventData().get("delayReason");
		String value = eventValue instanceof String text ? text : event.getEventType();
		return switch (value.toUpperCase(Locale.ROOT)) {
			case "RESTAURANT_PREPARATION_DELAY" ->
					Optional.of(SupportFacts.DelayReason.RESTAURANT_PREPARATION_DELAY);
			case "RIDER_UNAVAILABLE" -> Optional.of(SupportFacts.DelayReason.RIDER_UNAVAILABLE);
			case "HIGH_DEMAND" -> Optional.of(SupportFacts.DelayReason.HIGH_DEMAND);
			case "TRAFFIC_DELAY" -> Optional.of(SupportFacts.DelayReason.TRAFFIC_DELAY);
			case "WEATHER_DELAY" -> Optional.of(SupportFacts.DelayReason.WEATHER_DELAY);
			default -> Optional.empty();
		};
	}

	public record RiderFact(
			boolean assigned,
			Boolean available,
			RiderCurrentLocation location) {
	}
}
