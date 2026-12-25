package com.tomatolive.dispatch.service;

import com.tomatolive.dispatch.entity.DispatchOffer;
import com.tomatolive.dispatch.entity.DispatchOfferStatus;
import com.tomatolive.dispatch.repository.DispatchOfferRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

@Service
@RequiredArgsConstructor
public class OfferExpirationWorker {
	private final DispatchOfferRepository offerRepository;

	@Transactional
	public int expireBatch(int batchSize) {
		if (batchSize < 1) {
			throw new IllegalArgumentException("batchSize must be positive.");
		}
		OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
		List<DispatchOffer> offers = offerRepository.findExpiredPendingForUpdate(
				DispatchOfferStatus.PENDING, now, PageRequest.of(0, batchSize));
		for (DispatchOffer offer : offers) {
			offer.setStatus(DispatchOfferStatus.EXPIRED);
			offer.setRespondedAt(now);
		}
		if (!offers.isEmpty()) {
			offerRepository.saveAll(offers);
		}
		return offers.size();
	}
}
