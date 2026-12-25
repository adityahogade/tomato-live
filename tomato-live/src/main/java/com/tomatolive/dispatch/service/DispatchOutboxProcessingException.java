package com.tomatolive.dispatch.service;

import java.util.UUID;

public class DispatchOutboxProcessingException extends RuntimeException {
	private final UUID eventId;

	public DispatchOutboxProcessingException(UUID eventId, Throwable cause) {
		super("Failed to process dispatch outbox event " + eventId + ".", cause);
		this.eventId = eventId;
	}

	public UUID getEventId() {
		return eventId;
	}
}
