package com.tomatolive.rider.exception;

public class RiderLocationUnavailableException extends RuntimeException {
	public RiderLocationUnavailableException() {
		super("Rider location service is temporarily unavailable.");
	}

	public RiderLocationUnavailableException(Throwable cause) {
		super("Rider location service is temporarily unavailable.", cause);
	}
}
