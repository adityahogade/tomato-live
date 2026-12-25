package com.tomatolive.support.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SupportAiServiceTests {
	@Mock private SupportAiProvider provider;

	@Test
	void usesProviderOnlyForTopicSelection() {
		when(provider.classify("Where is my rider?")).thenReturn(SupportTopic.RIDER_LOCATION);
		SupportAiService service = new SupportAiService(provider, new SupportIntentClassifier());

		assertThat(service.classify("Where is my rider?")).isEqualTo(SupportTopic.RIDER_LOCATION);
		verify(provider).classify("Where is my rider?");
	}

	@Test
	void fallsBackToDeterministicClassificationWhenProviderIsUnavailable() {
		when(provider.classify("Has my payment completed?"))
				.thenThrow(new SupportAiProviderException("provider unavailable"));
		SupportAiService service = new SupportAiService(provider, new SupportIntentClassifier());

		assertThat(service.classify("Has my payment completed?")).isEqualTo(SupportTopic.PAYMENT);
	}
}
