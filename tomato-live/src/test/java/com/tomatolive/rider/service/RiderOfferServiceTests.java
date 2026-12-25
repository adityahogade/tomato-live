package com.tomatolive.rider.service;

import com.tomatolive.auth.entity.User;
import com.tomatolive.dispatch.entity.Assignment;
import com.tomatolive.dispatch.entity.DispatchOffer;
import com.tomatolive.dispatch.entity.DispatchOfferStatus;
import com.tomatolive.dispatch.exception.DispatchOfferException;
import com.tomatolive.dispatch.exception.RiderOfferForbiddenException;
import com.tomatolive.dispatch.repository.AssignmentRepository;
import com.tomatolive.dispatch.repository.DispatchOfferRepository;
import com.tomatolive.order.entity.CustomerOrder;
import com.tomatolive.order.entity.OrderStatus;
import com.tomatolive.order.repository.CustomerOrderRepository;
import com.tomatolive.order.repository.OrderEventRepository;
import com.tomatolive.rider.entity.Rider;
import com.tomatolive.rider.repository.RiderRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RiderOfferServiceTests {
	@Mock private RiderRepository riderRepository;
	@Mock private DispatchOfferRepository offerRepository;
	@Mock private AssignmentRepository assignmentRepository;
	@Mock private CustomerOrderRepository orderRepository;
	@Mock private OrderEventRepository orderEventRepository;

	private RiderOfferService service;
	private UUID riderId;
	private UUID userId;
	private UUID orderId;
	private UUID offerId;

	@BeforeEach
	void setUp() {
		service = new RiderOfferService(riderRepository, offerRepository,
				assignmentRepository, orderRepository, orderEventRepository);
		riderId = UUID.randomUUID();
		userId = UUID.randomUUID();
		orderId = UUID.randomUUID();
		offerId = UUID.randomUUID();
	}

	@Test
	void acceptsValidOfferAndCreatesOneAssignment() {
		User user = new User();
		user.setId(userId);
		user.setActive(true);
		Rider rider = new Rider();
		rider.setId(riderId);
		rider.setUser(user);
		rider.setAvailable(true);
		rider.setCapacity(2);
		CustomerOrder order = new CustomerOrder();
		order.setId(orderId);
		order.setStatus(OrderStatus.READY);
		DispatchOffer offer = offer(order, rider, DispatchOfferStatus.PENDING,
				OffsetDateTime.now(ZoneOffset.UTC).plusSeconds(30));

		when(riderRepository.findRiderIdByUserId(userId)).thenReturn(Optional.of(riderId));
		when(offerRepository.findOrderIdById(offerId)).thenReturn(Optional.of(orderId));
		when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
		when(riderRepository.findByIdForUpdate(riderId)).thenReturn(Optional.of(rider));
		when(offerRepository.findByIdForUpdate(offerId)).thenReturn(Optional.of(offer));
		when(assignmentRepository.findByOrderIdAndReleasedAtIsNull(orderId))
				.thenReturn(Optional.empty());
		when(assignmentRepository.countByRiderIdAndReleasedAtIsNull(riderId)).thenReturn(0L);
		when(offerRepository.findByOrderIdAndStatusOrderByCreatedAtAsc(
				orderId, DispatchOfferStatus.PENDING)).thenReturn(List.of(offer));
		when(assignmentRepository.saveAndFlush(any(Assignment.class))).thenAnswer(invocation -> {
			Assignment assignment = invocation.getArgument(0);
			assignment.setId(UUID.randomUUID());
			return assignment;
		});

		var response = service.acceptOffer(riderId, offerId, userId);

		assertThat(response.riderId()).isEqualTo(riderId);
		assertThat(response.orderId()).isEqualTo(orderId);
		assertThat(offer.getStatus()).isEqualTo(DispatchOfferStatus.ACCEPTED);
		assertThat(order.getAssignedRider()).isSameAs(rider);
		verify(orderEventRepository).saveAndFlush(any());
		verify(offerRepository).saveAll(List.of(offer));
	}

	@Test
	void rejectsOfferOwnedByAnotherRider() {
		Rider authenticated = rider(riderId, userId, true);
		Rider owner = rider(UUID.randomUUID(), UUID.randomUUID(), true);
		CustomerOrder order = new CustomerOrder();
		order.setId(orderId);
		DispatchOffer offer = offer(order, owner, DispatchOfferStatus.PENDING,
				OffsetDateTime.now(ZoneOffset.UTC).plusSeconds(30));

		when(riderRepository.findRiderIdByUserId(userId)).thenReturn(Optional.of(riderId));
		when(offerRepository.findOrderIdById(offerId)).thenReturn(Optional.of(orderId));
		when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
		when(riderRepository.findByIdForUpdate(riderId)).thenReturn(Optional.of(authenticated));
		when(offerRepository.findByIdForUpdate(offerId)).thenReturn(Optional.of(offer));

		assertThatThrownBy(() -> service.acceptOffer(riderId, offerId, userId))
				.isInstanceOf(DispatchOfferException.class)
				.hasFieldOrPropertyWithValue("error", DispatchOfferException.DispatchOfferError.FORBIDDEN);
	}

	@Test
	void rejectsExpiredOfferAndMarksItExpired() {
		Rider rider = rider(riderId, userId, true);
		CustomerOrder order = new CustomerOrder();
		order.setId(orderId);
		order.setStatus(OrderStatus.READY);
		DispatchOffer offer = offer(order, rider, DispatchOfferStatus.PENDING,
				OffsetDateTime.now(ZoneOffset.UTC).minusSeconds(1));

		when(riderRepository.findRiderIdByUserId(userId)).thenReturn(Optional.of(riderId));
		when(offerRepository.findOrderIdById(offerId)).thenReturn(Optional.of(orderId));
		when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
		when(riderRepository.findByIdForUpdate(riderId)).thenReturn(Optional.of(rider));
		when(offerRepository.findByIdForUpdate(offerId)).thenReturn(Optional.of(offer));

		assertThatThrownBy(() -> service.acceptOffer(riderId, offerId, userId))
				.isInstanceOf(DispatchOfferException.class)
				.hasFieldOrPropertyWithValue("error", DispatchOfferException.DispatchOfferError.EXPIRED);
		assertThat(offer.getStatus()).isEqualTo(DispatchOfferStatus.EXPIRED);
		verify(offerRepository).saveAndFlush(offer);
	}

	@Test
	void rejectsAtCapacity() {
		Rider rider = rider(riderId, userId, true);
		rider.setCapacity(1);
		CustomerOrder order = new CustomerOrder();
		order.setId(orderId);
		order.setStatus(OrderStatus.READY);
		DispatchOffer offer = offer(order, rider, DispatchOfferStatus.PENDING,
				OffsetDateTime.now(ZoneOffset.UTC).plusSeconds(30));

		when(riderRepository.findRiderIdByUserId(userId)).thenReturn(Optional.of(riderId));
		when(offerRepository.findOrderIdById(offerId)).thenReturn(Optional.of(orderId));
		when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
		when(riderRepository.findByIdForUpdate(riderId)).thenReturn(Optional.of(rider));
		when(offerRepository.findByIdForUpdate(offerId)).thenReturn(Optional.of(offer));
		when(assignmentRepository.findByOrderIdAndReleasedAtIsNull(orderId))
				.thenReturn(Optional.empty());
		when(assignmentRepository.countByRiderIdAndReleasedAtIsNull(riderId)).thenReturn(1L);

		assertThatThrownBy(() -> service.acceptOffer(riderId, offerId, userId))
				.isInstanceOf(DispatchOfferException.class)
				.hasFieldOrPropertyWithValue("error", DispatchOfferException.DispatchOfferError.CAPACITY_FULL);
	}

	@Test
	void forbidsRetrievingAnotherRidersOffers() {
		Rider requested = rider(UUID.randomUUID(), UUID.randomUUID(), true);
		Rider authenticated = rider(riderId, userId, true);
		when(riderRepository.findById(requested.getId())).thenReturn(Optional.of(requested));
		when(riderRepository.findByUserId(userId)).thenReturn(Optional.of(authenticated));

		assertThatThrownBy(() -> service.getOffers(requested.getId(), userId))
				.isInstanceOf(RiderOfferForbiddenException.class);
	}

	private Rider rider(UUID id, UUID uid, boolean active) {
		User user = new User();
		user.setId(uid);
		user.setActive(active);
		Rider rider = new Rider();
		rider.setId(id);
		rider.setUser(user);
		rider.setAvailable(true);
		rider.setCapacity(2);
		return rider;
	}

	private DispatchOffer offer(CustomerOrder order, Rider rider,
			DispatchOfferStatus status, OffsetDateTime expiresAt) {
		DispatchOffer offer = new DispatchOffer();
		offer.setId(offerId);
		offer.setOrder(order);
		offer.setRider(rider);
		offer.setStatus(status);
		offer.setExpiresAt(expiresAt);
		return offer;
	}
}
