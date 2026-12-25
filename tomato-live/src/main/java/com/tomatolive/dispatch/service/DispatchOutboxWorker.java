package com.tomatolive.dispatch.service;

import com.tomatolive.common.entity.OutboxEvent;
import com.tomatolive.common.repository.OutboxEventRepository;
import com.tomatolive.dispatch.config.DispatchProperties;
import com.tomatolive.dispatch.service.DispatchService.DispatchOutcome;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class DispatchOutboxWorker {
	private static final Logger log = LoggerFactory.getLogger(DispatchOutboxWorker.class);
	private static final String ORDER_READY = "ORDER_READY";

	private final OutboxEventRepository outboxEventRepository;
	private final DispatchService dispatchService;
	private final DispatchProperties dispatchProperties;

	@Transactional
	public Optional<UUID> processNext(Collection<UUID> excludedEventIds) {
		List<OutboxEvent> claimedEvents = excludedEventIds.isEmpty()
				? outboxEventRepository.claimUnpublishedBatch(1)
				: outboxEventRepository.claimUnpublishedBatchExcluding(1, excludedEventIds);
		if (claimedEvents.isEmpty()) {
			return Optional.empty();
		}

		OutboxEvent event = claimedEvents.getFirst();
		try {
			if (!ORDER_READY.equals(event.getEventType())) {
				parkUnsupportedEvent(event);
				return Optional.of(event.getId());
			}

			UUID orderId = orderIdFrom(event.getPayload());
			DispatchOutcome outcome = dispatchService.dispatchReadyOrder(orderId);
			if (outcome == DispatchOutcome.NO_ELIGIBLE_RIDERS) {
				log.info("No eligible riders for order {}; periodic redispatch will retry.",
						orderId);
			}
			event.setPublishedAt(OffsetDateTime.now(ZoneOffset.UTC));
			outboxEventRepository.saveAndFlush(event);
			return Optional.of(event.getId());
		} catch (RuntimeException exception) {
			throw new DispatchOutboxProcessingException(event.getId(), exception);
		}
	}

	private void parkUnsupportedEvent(OutboxEvent event) {
		int attempts = event.getAttempts() + 1;
		event.setAttempts(attempts);
		if (attempts >= dispatchProperties.unsupportedEventMaxAttempts()) {
			event.setPublishedAt(OffsetDateTime.now(ZoneOffset.UTC));
			outboxEventRepository.saveAndFlush(event);
			log.error("Unsupported outbox event was terminally parked, not processed: "
							+ "eventId={}, aggregateType={}, eventType={}, attempts={}.",
					event.getId(), event.getAggregateType(), event.getEventType(), attempts);
			return;
		}
		outboxEventRepository.saveAndFlush(event);
		log.warn("Unsupported outbox event will be retried: eventId={}, aggregateType={}, "
						+ "eventType={}, attempts={}.",
				event.getId(), event.getAggregateType(), event.getEventType(), attempts);
	}

	private UUID orderIdFrom(Map<String, Object> payload) {
		if (payload == null || !(payload.get("orderId") instanceof String orderId)) {
			throw new IllegalArgumentException("ORDER_READY payload must contain a string orderId.");
		}
		return UUID.fromString(orderId);
	}
}
