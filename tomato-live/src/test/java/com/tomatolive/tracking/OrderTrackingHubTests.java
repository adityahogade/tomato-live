package com.tomatolive.tracking;

import com.tomatolive.order.entity.OrderStatus;
import org.junit.jupiter.api.Test;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class OrderTrackingHubTests {
	private final OrderTrackingHub hub = new OrderTrackingHub();

	@Test
	void buffersEventsUntilInitialSnapshotHasBeenSent() {
		UUID orderId = UUID.randomUUID();
		RecordingEmitter emitter = new RecordingEmitter();
		OrderTrackingHub.Subscription subscription = hub.subscribe(orderId, emitter);
		hub.publish(event(orderId, "RIDER_LOCATION"));

		subscription.initialize(OrderTrackingEventFactory.initialStatus(
				orderId,
				new OrderTrackingSnapshot(OrderStatus.PICKED_UP, null, null)));

		assertThat(emitter.sentEvents).isEqualTo(2);
		assertThat(hub.subscriberCount(orderId)).isEqualTo(1);
	}

	@Test
	void heartbeatsReachSubscribersAndTerminalEventsCloseOnlyTheirOrderStream() {
		UUID orderId = UUID.randomUUID();
		UUID otherOrderId = UUID.randomUUID();
		UUID cancelledOrderId = UUID.randomUUID();
		RecordingEmitter terminalEmitter = new RecordingEmitter();
		RecordingEmitter otherEmitter = new RecordingEmitter();
		RecordingEmitter cancelledEmitter = new RecordingEmitter();
		hub.subscribe(orderId, terminalEmitter)
				.initialize(OrderTrackingEventFactory.initialStatus(
						orderId, new OrderTrackingSnapshot(OrderStatus.READY, null, null)));
		hub.subscribe(otherOrderId, otherEmitter)
				.initialize(OrderTrackingEventFactory.initialStatus(
						otherOrderId, new OrderTrackingSnapshot(OrderStatus.READY, null, null)));
		hub.subscribe(cancelledOrderId, cancelledEmitter)
				.initialize(OrderTrackingEventFactory.initialStatus(
						cancelledOrderId, new OrderTrackingSnapshot(OrderStatus.PLACED, null, null)));

		hub.heartbeat();
		hub.publish(event(orderId, "ORDER_STATUS", Map.of("status", "DELIVERED")));
		hub.publish(event(cancelledOrderId, "ORDER_STATUS", Map.of("status", "CANCELLED")));

		assertThat(terminalEmitter.sentEvents).isEqualTo(3);
		assertThat(terminalEmitter.completed).isEqualTo(1);
		assertThat(otherEmitter.sentEvents).isEqualTo(2);
		assertThat(otherEmitter.completed).isZero();
		assertThat(cancelledEmitter.completed).isEqualTo(1);
		assertThat(hub.subscriberCount(orderId)).isZero();
		assertThat(hub.subscriberCount(otherOrderId)).isEqualTo(1);
		assertThat(hub.subscriberCount(cancelledOrderId)).isZero();
	}

	@Test
	void disconnectingOneSubscriberDoesNotAffectAnother() {
		UUID orderId = UUID.randomUUID();
		RecordingEmitter disconnected = new RecordingEmitter();
		RecordingEmitter connected = new RecordingEmitter();
		OrderTrackingHub.Subscription disconnectedSubscription = hub.subscribe(orderId, disconnected);
		hub.subscribe(orderId, connected).initialize(
				OrderTrackingEventFactory.initialStatus(
						orderId, new OrderTrackingSnapshot(OrderStatus.READY, null, null)));
		disconnectedSubscription.initialize(OrderTrackingEventFactory.initialStatus(
				orderId, new OrderTrackingSnapshot(OrderStatus.READY, null, null)));
		disconnectedSubscription.disconnect();

		hub.publish(event(orderId, "RIDER_LOCATION"));

		assertThat(disconnected.sentEvents).isEqualTo(1);
		assertThat(connected.sentEvents).isEqualTo(2);
		assertThat(hub.subscriberCount(orderId)).isEqualTo(1);
	}

	@Test
	void removesEmittersWhenSendingFails() {
		UUID orderId = UUID.randomUUID();
		RecordingEmitter failedEmitter = new RecordingEmitter();
		OrderTrackingHub.Subscription subscription = hub.subscribe(orderId, failedEmitter);
		subscription.initialize(OrderTrackingEventFactory.initialStatus(
				orderId, new OrderTrackingSnapshot(OrderStatus.READY, null, null)));
		failedEmitter.failSends = true;

		hub.publish(event(orderId, "RIDER_LOCATION"));

		assertThat(hub.subscriberCount(orderId)).isZero();
	}

	private TrackingEvent event(UUID orderId, String name) {
		return event(orderId, name, Map.of());
	}

	private TrackingEvent event(UUID orderId, String name, Map<String, Object> data) {
		return TrackingEvent.create(name, orderId, Instant.now(), data);
	}

	private static class RecordingEmitter extends SseEmitter {
		private int sentEvents;
		private int completed;
		private boolean failSends;

		private RecordingEmitter() {
			super(60_000L);
		}

		@Override
		public void send(SseEventBuilder builder) throws IOException {
			if (failSends) {
				throw new IOException("Disconnected test client");
			}
			sentEvents++;
		}

		@Override
		public void complete() {
			completed++;
			super.complete();
		}
	}
}
