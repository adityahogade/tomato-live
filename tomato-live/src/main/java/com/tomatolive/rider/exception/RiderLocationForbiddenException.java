package com.tomatolive.rider.exception;

public class RiderLocationForbiddenException extends RuntimeException {
	public RiderLocationForbiddenException() {
		super("You can only update your own rider location.");
	}
}
