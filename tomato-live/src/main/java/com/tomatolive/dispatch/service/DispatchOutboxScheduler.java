package com.tomatolive.dispatch.service;

import com.tomatolive.dispatch.config.DispatchProperties;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

@Component
@RequiredArgsConstructor
public class DispatchOutboxScheduler {
	private static final Logger log = LoggerFactory.getLogger(DispatchOutboxScheduler.class);

	private final DispatchOutboxWorker dispatchOutboxWorker;
	private final OutboxFailureRecorder outboxFailureRecorder;
	private final DispatchProperties dispatchProperties;

	@Scheduled(fixedDelayString = "${app.dispatch.outbox-poll-interval:1s}")
	public void poll() {
		Set<UUID> handledThisPoll = new HashSet<>();
		for (int index = 0; index < dispatchProperties.outboxBatchSize(); index++) {
			try {
				var processed = dispatchOutboxWorker.processNext(handledThisPoll);
				if (processed.isEmpty()) {
					return;
				}
				handledThisPoll.add(processed.get());
			} catch (DispatchOutboxProcessingException exception) {
				handledThisPoll.add(exception.getEventId());
				try {
					outboxFailureRecorder.recordFailure(exception.getEventId());
				} catch (RuntimeException recordingException) {
					log.error("Could not record failure for outbox event {}.",
							exception.getEventId(), recordingException);
				}
				log.error("Dispatch outbox event {} failed and remains retryable.",
						exception.getEventId(), exception);
			} catch (RuntimeException exception) {
				log.error("Dispatch outbox polling failed; the next scheduled poll will retry.",
						exception);
				return;
			}
		}
	}
}
