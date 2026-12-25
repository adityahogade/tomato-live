package com.tomatolive.rider.exception;

public class RiderNotFoundException extends RuntimeException {
	public RiderNotFoundException() {
		super("Rider not found.");
	}
}
