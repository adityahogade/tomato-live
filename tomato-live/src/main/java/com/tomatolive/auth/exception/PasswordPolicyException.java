package com.tomatolive.auth.exception;

public class PasswordPolicyException extends RuntimeException {
	public PasswordPolicyException() {
		super("Password must be no more than 72 UTF-8 bytes.");
	}
}
