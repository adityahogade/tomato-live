package com.tomatolive.dispatch.service;

import com.tomatolive.dispatch.entity.DispatchOffer;
import com.tomatolive.dispatch.entity.DispatchOfferStatus;
import com.tomatolive.dispatch.repository.DispatchOfferRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Pageable;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OfferExpirationWorkerTests {
	@Mock private DispatchOfferRepository offerRepository;

	@Test
	void expiresOnlyReturnedPendingOffersInBoundedBatch() {
		DispatchOffer expired = new DispatchOffer();
		expired.setStatus(DispatchOfferStatus.PENDING);
		expired.setExpiresAt(OffsetDateTime.now(ZoneOffset.UTC).minusSeconds(1));
		when(offerRepository.findExpiredPendingForUpdate(
				eq(DispatchOfferStatus.PENDING), any(OffsetDateTime.class), any(Pageable.class)))
				.thenReturn(List.of(expired));

		OfferExpirationWorker worker = new OfferExpirationWorker(offerRepository);
		int count = worker.expireBatch(10);

		assertThat(count).isEqualTo(1);
		assertThat(expired.getStatus()).isEqualTo(DispatchOfferStatus.EXPIRED);
		verify(offerRepository).saveAll(List.of(expired));
	}
}
