package com.tomatolive.support.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class SupportAiService {
	private final SupportAiProvider provider;
	private final SupportIntentClassifier fallbackClassifier;

	public SupportTopic classify(String question) {
		try {
			return provider.classify(question);
		} catch (SupportAiProviderException providerFailure) {
			return fallbackClassifier.classify(question);
		}
	}
}
