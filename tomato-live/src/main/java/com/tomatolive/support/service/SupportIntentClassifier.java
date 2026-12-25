package com.tomatolive.support.service;

import org.springframework.stereotype.Component;

import java.util.Locale;

@Component
public class SupportIntentClassifier {
	public SupportTopic classify(String question) {
		String normalized = question.toLowerCase(Locale.ROOT);
		if (containsAny(normalized, "payment", "paid", "refund", "charge")) {
			return SupportTopic.PAYMENT;
		}
		if (containsAny(normalized, "assigned", "assignment")) {
			return SupportTopic.ASSIGNMENT;
		}
		if (containsAny(normalized, "location", "rider", "courier")) {
			return SupportTopic.RIDER_LOCATION;
		}
		if (containsAny(normalized, "timeline", "history", "when")) {
			return SupportTopic.TIMELINE;
		}
		if (containsAny(normalized, "delay", "late", "traffic", "weather")) {
			return SupportTopic.DELAY;
		}
		if (containsAny(normalized, "status", "accepted", "preparing", "ready", "delivered",
				"where is my order", "where's my order", "where is the order")) {
			return SupportTopic.ORDER_STATUS;
		}
		return SupportTopic.GENERAL;
	}

	private boolean containsAny(String text, String... terms) {
		for (String term : terms) {
			if (text.contains(term)) {
				return true;
			}
		}
		return false;
	}
}
