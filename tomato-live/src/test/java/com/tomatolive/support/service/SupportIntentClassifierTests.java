package com.tomatolive.support.service;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class SupportIntentClassifierTests {
	private final SupportIntentClassifier classifier = new SupportIntentClassifier();

	@Test
	void distinguishesOrderStatusFromRiderLocationAndAssignmentQuestions() {
		assertThat(classifier.classify("Where is my order?"))
				.isEqualTo(SupportTopic.ORDER_STATUS);
		assertThat(classifier.classify("Where is my rider?"))
				.isEqualTo(SupportTopic.RIDER_LOCATION);
		assertThat(classifier.classify("Has a rider been assigned?"))
				.isEqualTo(SupportTopic.ASSIGNMENT);
	}
}
