package com.tomatolive.tracking;

import com.tomatolive.order.entity.OrderStatus;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class OrderTrackingEventFactoryTests {
	@Test
	void createsInitialStatusEventWithAssignmentVisibleToAuthorizedSubscriber() {
		UUID orderId = UUID.randomUUID();
		UUID assignmentId = UUID.randomUUID();
		UUID riderId = UUID.randomUUID();

		TrackingEvent event = OrderTrackingEventFactory.initialStatus(
				orderId,
				new OrderTrackingSnapshot(OrderStatus.PICKED_UP, assignmentId, riderId));

		assertThat(event.event()).isEqualTo("ORDER_STATUS");
		assertThat(event.order_id()).isEqualTo(orderId);
		assertThat(event.timestamp()).isNotNull();
		assertThat(event.data()).containsEntry("status", "PICKED_UP")
				.containsEntry("assignmentId", assignmentId)
				.containsEntry("riderId", riderId);
	}

	@Test
	void omitsAssignmentDetailsBeforeAnOrderHasBeenAssigned() {
		TrackingEvent event = OrderTrackingEventFactory.initialStatus(
				UUID.randomUUID(),
				new OrderTrackingSnapshot(OrderStatus.PLACED, null, null));

		assertThat(event.data()).containsEntry("status", "PLACED")
				.doesNotContainKeys("assignmentId", "riderId");
	}
}
