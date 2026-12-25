package com.tomatolive.tracking;

import com.tomatolive.auth.entity.UserRole;
import com.tomatolive.order.entity.OrderStatus;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.UUID;

@Service
@RequiredArgsConstructor
public class OrderTrackingService {
	private final OrderTrackingSnapshotService snapshotService;
	private final OrderTrackingHub trackingHub;
	private final TrackingProperties properties;

	public SseEmitter openStream(UUID orderId, UUID userId, UserRole role) {
		snapshotService.getAuthorizedSnapshot(orderId, userId, role);

		OrderTrackingHub.Subscription subscription =
				trackingHub.subscribe(orderId, properties.connectionTimeout().toMillis());
		try {
			OrderTrackingSnapshot snapshot =
					snapshotService.getAuthorizedSnapshot(orderId, userId, role);
			subscription.initialize(OrderTrackingEventFactory.initialStatus(orderId, snapshot));
			if (isTerminal(snapshot.status())) {
				subscription.complete();
			}
			return subscription.emitter();
		} catch (RuntimeException exception) {
			subscription.disconnect();
			throw exception;
		}
	}

	private boolean isTerminal(OrderStatus status) {
		return status == OrderStatus.DELIVERED || status == OrderStatus.CANCELLED;
	}
}
