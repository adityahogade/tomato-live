package com.tomatolive.tracking;

import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class OrderTrackingHeartbeatScheduler {
	private final OrderTrackingHub trackingHub;

	@Scheduled(fixedDelayString = "${app.tracking.heartbeat-interval:15s}")
	public void sendHeartbeats() {
		trackingHub.heartbeat();
	}
}
