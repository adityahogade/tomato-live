package com.tomatolive.rider.service;

import com.tomatolive.dispatch.entity.Assignment;
import com.tomatolive.dispatch.entity.DispatchOffer;
import com.tomatolive.dispatch.entity.DispatchOfferStatus;
import com.tomatolive.dispatch.exception.DispatchOfferException;
import com.tomatolive.dispatch.exception.DispatchOfferException.DispatchOfferError;
import com.tomatolive.dispatch.exception.RiderOfferForbiddenException;
import com.tomatolive.dispatch.repository.AssignmentRepository;
import com.tomatolive.dispatch.repository.DispatchOfferRepository;
import com.tomatolive.order.entity.CustomerOrder;
import com.tomatolive.order.entity.OrderEvent;
import com.tomatolive.order.entity.OrderStatus;
import com.tomatolive.order.repository.CustomerOrderRepository;
import com.tomatolive.order.repository.OrderEventRepository;
import com.tomatolive.rider.dto.RiderOfferAcceptanceResponse;
import com.tomatolive.rider.dto.RiderOfferResponse;
import com.tomatolive.rider.entity.Rider;
import com.tomatolive.rider.exception.RiderNotFoundException;
import com.tomatolive.rider.repository.RiderRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class RiderOfferService {
	private final RiderRepository riderRepository;
	private final DispatchOfferRepository offerRepository;
	private final AssignmentRepository assignmentRepository;
	private final CustomerOrderRepository orderRepository;
	private final OrderEventRepository orderEventRepository;

	@Transactional(readOnly = true)
	public RiderOfferResponse getOffers(UUID riderId, UUID authenticatedUserId) {
		Rider requestedRider = riderRepository.findById(riderId)
				.orElseThrow(RiderNotFoundException::new);
		Rider authenticatedRider = riderRepository.findByUserId(authenticatedUserId)
				.orElseThrow(RiderNotFoundException::new);
		if (!requestedRider.getId().equals(authenticatedRider.getId())) {
			throw new RiderOfferForbiddenException();
		}

		OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
		List<RiderOfferResponse.RiderOfferItem> offers =
				offerRepository.findByRiderIdAndStatusAndExpiresAtAfterOrderByCreatedAtDesc(
						riderId, DispatchOfferStatus.PENDING, now).stream()
						.map(offer -> new RiderOfferResponse.RiderOfferItem(
								offer.getId(), offer.getOrder().getId()))
						.toList();
		return new RiderOfferResponse(offers);
	}

	@Transactional(noRollbackFor = DispatchOfferException.class)
	public RiderOfferAcceptanceResponse acceptOffer(
			UUID riderId, UUID offerId, UUID authenticatedUserId) {
		UUID authenticatedRiderId = riderRepository.findRiderIdByUserId(authenticatedUserId)
				.orElseThrow(RiderNotFoundException::new);
		if (!riderId.equals(authenticatedRiderId)) {
			throw new RiderOfferForbiddenException();
		}

		UUID orderId = offerRepository.findOrderIdById(offerId)
				.orElseThrow(() -> new DispatchOfferException(DispatchOfferError.NOT_FOUND));

		CustomerOrder order = orderRepository.findByIdForUpdate(orderId)
				.orElseThrow(() -> new DispatchOfferException(DispatchOfferError.NOT_FOUND));
		Rider rider = riderRepository.findByIdForUpdate(riderId)
				.orElseThrow(RiderNotFoundException::new);
		DispatchOffer lockedOffer = offerRepository.findByIdForUpdate(offerId)
				.orElseThrow(() -> new DispatchOfferException(DispatchOfferError.NOT_FOUND));

		if (!lockedOffer.getRider().getId().equals(riderId)) {
			throw new DispatchOfferException(DispatchOfferError.FORBIDDEN);
		}
		if (lockedOffer.getStatus() == DispatchOfferStatus.ACCEPTED) {
			throw new DispatchOfferException(DispatchOfferError.ALREADY_ACCEPTED);
		}
		if (lockedOffer.getStatus() != DispatchOfferStatus.PENDING) {
			throw new DispatchOfferException(DispatchOfferError.CONFLICT);
		}
		OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
		if (!lockedOffer.getExpiresAt().isAfter(now)) {
			lockedOffer.setStatus(DispatchOfferStatus.EXPIRED);
			lockedOffer.setRespondedAt(now);
			offerRepository.saveAndFlush(lockedOffer);
			throw new DispatchOfferException(DispatchOfferError.EXPIRED);
		}
		if (order.getStatus() != OrderStatus.READY) {
			throw new DispatchOfferException(DispatchOfferError.ORDER_NOT_READY);
		}
		if (order.getAssignedRider() != null
				|| assignmentRepository.findByOrderIdAndReleasedAtIsNull(order.getId()).isPresent()) {
			throw new DispatchOfferException(DispatchOfferError.ORDER_ALREADY_ASSIGNED);
		}
		if (!Boolean.TRUE.equals(rider.getAvailable())
				|| !Boolean.TRUE.equals(rider.getUser().getActive())) {
			throw new DispatchOfferException(DispatchOfferError.RIDER_INACTIVE_OR_UNAVAILABLE);
		}
		long activeAssignments = assignmentRepository.countByRiderIdAndReleasedAtIsNull(riderId);
		if (rider.getCapacity() == null || activeAssignments >= rider.getCapacity()) {
			throw new DispatchOfferException(DispatchOfferError.CAPACITY_FULL);
		}

		Assignment assignment = new Assignment();
		assignment.setOrder(order);
		assignment.setRider(rider);
		assignment = assignmentRepository.saveAndFlush(assignment);

		lockedOffer.setStatus(DispatchOfferStatus.ACCEPTED);
		lockedOffer.setRespondedAt(now);
		offerRepository.save(lockedOffer);

		List<DispatchOffer> competingOffers =
				offerRepository.findByOrderIdAndStatusOrderByCreatedAtAsc(
						order.getId(), DispatchOfferStatus.PENDING);
		for (DispatchOffer competingOffer : competingOffers) {
			if (!competingOffer.getId().equals(lockedOffer.getId())) {
				competingOffer.setStatus(DispatchOfferStatus.EXPIRED);
				competingOffer.setRespondedAt(now);
			}
		}
		offerRepository.saveAll(competingOffers);

		order.setAssignedRider(rider);
		orderRepository.saveAndFlush(order);

		OrderEvent event = new OrderEvent();
		event.setOrder(order);
		event.setEventType("RIDER_ASSIGNED");
		event.setFromStatus(OrderStatus.READY.name());
		event.setToStatus(OrderStatus.READY.name());
		event.setEventData(Map.of(
				"riderId", riderId.toString(),
				"offerId", offerId.toString(),
				"assignmentId", assignment.getId().toString()));
		orderEventRepository.saveAndFlush(event);

		return new RiderOfferAcceptanceResponse(
				assignment.getId(), offerId, order.getId(), riderId);
	}
}
