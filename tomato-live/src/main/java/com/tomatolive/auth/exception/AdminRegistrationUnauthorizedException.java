package com.tomatolive.auth.exception;

public class AdminRegistrationUnauthorizedException extends RuntimeException {
	public AdminRegistrationUnauthorizedException() {
		super("Invalid admin registration secret.");
	}
}
