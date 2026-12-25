package com.tomatolive.tracking;

import com.tomatolive.order.entity.OrderStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.concurrent.atomic.AtomicBoolean;

@Component
public class OrderTrackingHub {
	private static final Logger log = LoggerFactory.getLogger(OrderTrackingHub.class);
	private final ConcurrentHashMap<UUID, CopyOnWriteArraySet<Subscription>> subscriptions =
			new ConcurrentHashMap<>();

	public Subscription subscribe(UUID orderId, long timeoutMillis) {
		return subscribe(orderId, new SseEmitter(timeoutMillis));
	}

	Subscription subscribe(UUID orderId, SseEmitter emitter) {
		Subscription subscription = new Subscription(orderId, emitter);
		subscriptions.computeIfAbsent(orderId, ignored -> new CopyOnWriteArraySet<>())
				.add(subscription);
		emitter.onCompletion(subscription::remove);
		emitter.onTimeout(subscription::remove);
		emitter.onError(ignored -> subscription.remove());
		return subscription;
	}

	public void publish(TrackingEvent event) {
		CopyOnWriteArraySet<Subscription> orderSubscriptions =
				subscriptions.get(event.order_id());
		if (orderSubscriptions == null) {
			return;
		}
		orderSubscriptions.forEach(subscription -> subscription.publish(event));
		if (isTerminalStatus(event)) {
			orderSubscriptions.forEach(Subscription::complete);
		}
	}

	public void heartbeat() {
		subscriptions.forEach((orderId, orderSubscriptions) -> {
			TrackingEvent event = TrackingEvent.create(
					"HEARTBEAT", orderId, Instant.now(), Map.of());
			orderSubscriptions.forEach(subscription -> subscription.publish(event));
		});
	}

	int subscriberCount(UUID orderId) {
		CopyOnWriteArraySet<Subscription> orderSubscriptions = subscriptions.get(orderId);
		return orderSubscriptions == null ? 0 : orderSubscriptions.size();
	}

	private boolean isTerminalStatus(TrackingEvent event) {
		if (!"ORDER_STATUS".equals(event.event())) {
			return false;
		}
		Object status = event.data().get("status");
		return OrderStatus.DELIVERED.name().equals(status)
				|| OrderStatus.CANCELLED.name().equals(status);
	}

	private void remove(UUID orderId, Subscription subscription) {
		subscriptions.computeIfPresent(orderId, (ignored, orderSubscriptions) -> {
			orderSubscriptions.remove(subscription);
			return orderSubscriptions.isEmpty() ? null : orderSubscriptions;
		});
	}

	public final class Subscription {
		private final UUID orderId;
		private final SseEmitter emitter;
		private final Object lock = new Object();
		private final ArrayDeque<TrackingEvent> pendingEvents = new ArrayDeque<>();
		private final AtomicBoolean closed = new AtomicBoolean();
		private boolean initialized;

		private Subscription(UUID orderId, SseEmitter emitter) {
			this.orderId = orderId;
			this.emitter = emitter;
		}

		public SseEmitter emitter() {
			return emitter;
		}

		public void initialize(TrackingEvent initialEvent) {
			synchronized (lock) {
				if (closed.get()) {
					return;
				}
				if (!send(initialEvent)) {
					return;
				}
				initialized = true;
				while (!pendingEvents.isEmpty() && !closed.get()) {
					if (!send(pendingEvents.removeFirst())) {
						return;
					}
				}
			}
		}

		private void publish(TrackingEvent event) {
			synchronized (lock) {
				if (closed.get()) {
					return;
				}
				if (!initialized) {
					pendingEvents.addLast(event);
					return;
				}
				send(event);
			}
		}

		private boolean send(TrackingEvent event) {
			try {
				emitter.send(SseEmitter.event()
						.name(event.event())
						.data(event, MediaType.APPLICATION_JSON));
				return true;
			} catch (IOException | IllegalStateException exception) {
				log.debug("Removing disconnected tracking subscriber for order {}.", orderId,
						exception);
				remove();
				try {
					emitter.completeWithError(exception);
				} catch (IllegalStateException ignored) {
					log.trace("Tracking emitter was already completed for order {}.", orderId);
				}
				return false;
			}
		}

		void complete() {
			if (closed.compareAndSet(false, true)) {
				OrderTrackingHub.this.remove(orderId, this);
				emitter.complete();
			}
		}

		void disconnect() {
			remove();
		}

		private void remove() {
			if (closed.compareAndSet(false, true)) {
				OrderTrackingHub.this.remove(orderId, this);
			}
		}
	}
}
