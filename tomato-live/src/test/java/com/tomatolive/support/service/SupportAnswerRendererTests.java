package com.tomatolive.support.service;

import com.tomatolive.order.entity.OrderStatus;
import com.tomatolive.rider.service.RiderCurrentLocation;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class SupportAnswerRendererTests {
	private final SupportAnswerRenderer renderer = new SupportAnswerRenderer();

	@Test
	void rendersOnlyPersistedOrderFactsAndDoesNotTurnTopicClassificationIntoAiClaims() {
		SupportFacts facts = new SupportFacts(
				OrderStatus.PLACED,
				OffsetDateTime.parse("2026-01-01T10:00:00Z"),
				OffsetDateTime.parse("2026-01-01T10:01:00Z"),
				false, null, null, List.of(), null, SupportFacts.DelayReason.UNKNOWN);

		assertThat(renderer.render(SupportTopic.ORDER_STATUS, facts))
				.contains("PLACED")
				.doesNotContain("ACCEPTED", "DELIVERED");
		assertThat(renderer.render(SupportTopic.DELAY, facts))
				.contains("cannot currently be confirmed")
				.doesNotContain("traffic caused", "weather caused");
		assertThat(renderer.render(SupportTopic.PAYMENT, facts))
				.contains("cannot be verified");
	}

	@Test
	void rendersLocationAsCurrentOnlyWhenToolProvidedFreshCoordinates() {
		SupportFacts facts = new SupportFacts(
				OrderStatus.PICKED_UP,
				OffsetDateTime.now().minusMinutes(10),
				OffsetDateTime.now(),
				true, true,
				new RiderCurrentLocation(18.123, 74.123, Instant.parse("2026-01-01T10:00:00Z")),
				List.of(), null, SupportFacts.DelayReason.UNKNOWN);

		assertThat(renderer.render(SupportTopic.RIDER_LOCATION, facts))
				.contains("18.123", "74.123", "An ETA cannot currently be verified.");
	}
}
