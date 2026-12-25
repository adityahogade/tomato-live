package com.tomatolive.order.exception;

public class RestaurantNotFoundException extends RuntimeException {
	public RestaurantNotFoundException() {
		super("Restaurant not found.");
	}
}
