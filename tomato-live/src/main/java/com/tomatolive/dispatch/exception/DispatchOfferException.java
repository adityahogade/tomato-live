package com.tomatolive.dispatch.exception;

public class DispatchOfferException extends RuntimeException {
	private final DispatchOfferError error;

	public DispatchOfferException(DispatchOfferError error) {
		super(error.message());
		this.error = error;
	}

	public DispatchOfferError error() {
		return error;
	}

	public enum DispatchOfferError {
		NOT_FOUND("Offer not found."),
		FORBIDDEN("The offer belongs to another rider."),
		ALREADY_ACCEPTED("The offer has already been accepted."),
		EXPIRED("The offer has expired."),
		ORDER_NOT_READY("The order is no longer ready."),
		ORDER_ALREADY_ASSIGNED("The order already has an active assignment."),
		RIDER_INACTIVE_OR_UNAVAILABLE("The rider is inactive or unavailable."),
		CAPACITY_FULL("The rider capacity is full."),
		CONFLICT("The offer conflicts with the current resource state.");

		private final String message;

		DispatchOfferError(String message) {
			this.message = message;
		}

		public String message() {
			return message;
		}
	}
}
