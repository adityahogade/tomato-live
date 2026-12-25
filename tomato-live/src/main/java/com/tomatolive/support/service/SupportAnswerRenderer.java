package com.tomatolive.support.service;

import org.springframework.stereotype.Component;

import java.util.stream.Collectors;

@Component
public class SupportAnswerRenderer {
	public String render(SupportTopic topic, SupportFacts facts) {
		return switch (topic) {
			case ORDER_STATUS -> "Your order's current status is " + facts.status()
					+ ". It was created at " + facts.createdAt()
					+ " and last updated at " + facts.updatedAt() + ".";
			case RIDER_LOCATION -> renderLocation(facts);
			case ASSIGNMENT -> facts.riderAssigned()
					? "An active rider assignment is recorded for your order."
					: "No active rider assignment is currently recorded.";
			case PAYMENT -> renderPayment(facts);
			case TIMELINE -> renderTimeline(facts);
			case DELAY -> renderDelay(facts);
			case GENERAL -> "Your order's current status is " + facts.status()
					+ ". Ask about its status, rider location, payment, timeline, or delay reason for details.";
		};
	}

	private String renderLocation(SupportFacts facts) {
		if (!facts.riderAssigned()) {
			return "No active rider assignment is currently recorded, so a rider location cannot be verified.";
		}
		if (!Boolean.TRUE.equals(facts.riderAvailable())) {
			return "An active rider is assigned, but the rider is marked unavailable; a current location and ETA cannot be verified.";
		}
		if (facts.riderLocation() == null) {
			return "An active rider is assigned, but no fresh location is available; a current location and ETA cannot be verified.";
		}
		var location = facts.riderLocation();
		return "The latest fresh rider location is latitude " + location.latitude()
				+ ", longitude " + location.longitude()
				+ ", updated at " + location.updatedAt() + ". An ETA cannot currently be verified.";
	}

	private String renderPayment(SupportFacts facts) {
		if (facts.payment() == null) {
			return "No payment record is currently available, so payment completion cannot be verified.";
		}
		return "The recorded payment status is " + facts.payment().status()
				+ " for amount " + facts.payment().amount() + ".";
	}

	private String renderTimeline(SupportFacts facts) {
		if (facts.timeline().isEmpty()) {
			return "No order timeline events are currently available.";
		}
		String entries = facts.timeline().stream()
				.map(entry -> entry.createdAt() + ": " + entry.eventType()
						+ (entry.toStatus() == null ? "" : " (" + entry.toStatus() + ")"))
				.collect(Collectors.joining("; "));
		return "Recorded order timeline: " + entries + ".";
	}

	private String renderDelay(SupportFacts facts) {
		if (facts.delayReason() == SupportFacts.DelayReason.UNKNOWN) {
			return "No verified delay reason is recorded. A cause such as traffic or weather cannot currently be confirmed.";
		}
		return "The recorded delay reason is " + facts.delayReason() + ".";
	}
}
