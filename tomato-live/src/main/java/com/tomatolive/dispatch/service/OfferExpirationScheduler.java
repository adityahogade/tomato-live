package com.tomatolive.dispatch.service;

import com.tomatolive.dispatch.config.DispatchProperties;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class OfferExpirationScheduler {
	private static final Logger log =
			LoggerFactory.getLogger(OfferExpirationScheduler.class);
	private final OfferExpirationWorker expirationWorker;
	private final DispatchProperties dispatchProperties;

	@Scheduled(fixedDelayString = "${app.dispatch.offer-expiration-interval:1s}")
	public void poll() {
		try {
			expirationWorker.expireBatch(dispatchProperties.offerExpirationBatchSize());
		} catch (RuntimeException exception) {
			log.error("Could not expire dispatched rider offers; the next poll will retry.",
					exception);
		}
	}
}
