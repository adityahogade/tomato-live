package com.tomatolive.dispatch.service;

import com.tomatolive.dispatch.config.DispatchProperties;
import com.tomatolive.dispatch.entity.DispatchOfferStatus;
import com.tomatolive.order.entity.OrderStatus;
import com.tomatolive.order.repository.CustomerOrderRepository;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

@Component
@RequiredArgsConstructor
public class ReadyOrderRedispatchScheduler {
	private static final Logger log = LoggerFactory.getLogger(ReadyOrderRedispatchScheduler.class);

	private final CustomerOrderRepository orderRepository;
	private final ReadyOrderRedispatchWorker redispatchWorker;
	private final DispatchProperties dispatchProperties;

	@Scheduled(fixedDelayString = "${app.dispatch.redispatch-interval:30s}")
	public void poll() {
		List<UUID> orderIds;
		try {
			orderIds = orderRepository.findReadyOrderIdsForRedispatch(
					OrderStatus.READY,
					DispatchOfferStatus.PENDING,
					OffsetDateTime.now(ZoneOffset.UTC),
					PageRequest.of(0, dispatchProperties.redispatchBatchSize()));
		} catch (RuntimeException exception) {
			log.error("Could not query READY orders for redispatch; the next poll will retry.",
					exception);
			return;
		}

		for (UUID orderId : orderIds) {
			try {
				redispatchWorker.redispatch(orderId);
			} catch (RuntimeException exception) {
				log.error("Could not retry dispatch for READY order {}.", orderId, exception);
			}
		}
	}
}
