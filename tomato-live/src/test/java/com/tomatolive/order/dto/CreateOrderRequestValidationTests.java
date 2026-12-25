package com.tomatolive.order.dto;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class CreateOrderRequestValidationTests {
	private static ValidatorFactory validatorFactory;
	private static Validator validator;

	@BeforeAll
	static void createValidator() {
		validatorFactory = Validation.buildDefaultValidatorFactory();
		validator = validatorFactory.getValidator();
	}

	@AfterAll
	static void closeValidatorFactory() {
		validatorFactory.close();
	}

	@Test
	void rejectsOutOfRangeCoordinatesEmptyItemsAndInvalidItemValues() {
		CreateOrderRequest invalid = new CreateOrderRequest(
				UUID.randomUUID(),
				91.0,
				181.0,
				List.of(new OrderItemRequest(" ", 0, new BigDecimal("-1"))));

		assertThat(validator.validate(invalid)).isNotEmpty();
		assertThat(validator.validate(new CreateOrderRequest(
				UUID.randomUUID(), 0.0, 0.0, List.of()))).isNotEmpty();
	}
}
