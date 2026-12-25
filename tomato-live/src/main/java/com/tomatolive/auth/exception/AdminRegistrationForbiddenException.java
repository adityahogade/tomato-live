package com.tomatolive.auth.exception;

public class AdminRegistrationForbiddenException extends RuntimeException {
	public AdminRegistrationForbiddenException() {
		super("Public registration cannot create administrator accounts.");
	}
}
