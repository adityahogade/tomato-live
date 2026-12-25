package com.tomatolive.dispatch.service;

import com.tomatolive.dispatch.config.DispatchProperties;
import com.tomatolive.dispatch.entity.DispatchOffer;
import com.tomatolive.dispatch.entity.DispatchOfferStatus;
import com.tomatolive.dispatch.repository.AssignmentRepository;
import com.tomatolive.dispatch.repository.DispatchOfferRepository;
import com.tomatolive.order.entity.CustomerOrder;
import com.tomatolive.order.entity.OrderStatus;
import com.tomatolive.order.repository.CustomerOrderRepository;
import com.tomatolive.rider.dto.NearbyRider;
import com.tomatolive.rider.repository.RiderRepository;
import com.tomatolive.rider.service.NearbyRiderService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class DispatchService {
	private final CustomerOrderRepository orderRepository;
	private final AssignmentRepository assignmentRepository;
	private final DispatchOfferRepository offerRepository;
	private final RiderRepository riderRepository;
	private final NearbyRiderService nearbyRiderService;
	private final DispatchProperties dispatchProperties;

	@Transactional(propagation = Propagation.MANDATORY)
	public DispatchOutcome dispatchReadyOrder(UUID orderId) {
		CustomerOrder order = orderRepository.findByIdForUpdate(orderId)
				.orElseThrow(() -> new IllegalStateException(
						"ORDER_READY references a missing order: " + orderId));
		if (order.getStatus() != OrderStatus.READY) {
			return DispatchOutcome.ORDER_NOT_READY;
		}
		if (order.getAssignedRider() != null
				|| assignmentRepository.findByOrderIdAndReleasedAtIsNull(orderId).isPresent()) {
			return DispatchOutcome.ASSIGNMENT_ALREADY_EXISTS;
		}
		OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
		if (offerRepository.existsByOrderIdAndStatusAndExpiresAtAfter(
				orderId, DispatchOfferStatus.PENDING, now)) {
			return DispatchOutcome.PENDING_OFFER_ALREADY_EXISTS;
		}

		List<NearbyRider> candidates = nearbyRiderService.findNearbyAvailableRiders(
				order.getRestaurant().getLatitude(),
				order.getRestaurant().getLongitude());
		if (candidates.isEmpty()) {
			return DispatchOutcome.NO_ELIGIBLE_RIDERS;
		}

		DispatchOffer offer = new DispatchOffer();
		offer.setOrder(order);
		offer.setRider(riderRepository.getReferenceById(candidates.getFirst().riderId()));
		offer.setStatus(DispatchOfferStatus.PENDING);
		offer.setExpiresAt(OffsetDateTime.now(ZoneOffset.UTC)
				.plus(dispatchProperties.offerTimeout()));
		DispatchOffer savedOffer = offerRepository.saveAndFlush(offer);
		savedOffer.setExpiresAt(savedOffer.getCreatedAt().plus(dispatchProperties.offerTimeout()));
		return DispatchOutcome.OFFER_CREATED;
	}

	public enum DispatchOutcome {
		OFFER_CREATED,
		ORDER_NOT_READY,
		ASSIGNMENT_ALREADY_EXISTS,
		PENDING_OFFER_ALREADY_EXISTS,
		NO_ELIGIBLE_RIDERS
	}
}
