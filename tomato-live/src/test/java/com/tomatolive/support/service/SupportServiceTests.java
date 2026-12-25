package com.tomatolive.support.service;

import com.tomatolive.auth.entity.UserRole;
import com.tomatolive.order.dto.OrderResponse;
import com.tomatolive.order.entity.OrderStatus;
import com.tomatolive.order.exception.OrderNotFoundException;
import com.tomatolive.order.service.OrderService;
import com.tomatolive.support.dto.SupportAskRequest;
import com.tomatolive.support.dto.SupportAskResponse;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SupportServiceTests {
	@Mock private OrderService orderService;
	@Mock private SupportToolService toolService;
	@Mock private SupportAiService aiService;
	@Mock private SupportAnswerRenderer answerRenderer;

	@Test
	void retrievesFactsOnlyAfterOrderServiceAuthorizesTheCustomer() {
		UUID userId = UUID.randomUUID();
		UUID orderId = UUID.randomUUID();
		SupportAskRequest request = new SupportAskRequest(orderId, "What is my status?");
		when(orderService.getOrder(orderId, userId, UserRole.CUSTOMER))
				.thenThrow(new AccessDeniedException("Forbidden."));
		SupportService service = new SupportService(
				orderService, toolService, aiService, answerRenderer);

		assertThatThrownBy(() -> service.answer(userId, UserRole.CUSTOMER, request))
				.isInstanceOf(OrderNotFoundException.class);
		verify(toolService, never()).collectFacts(eq(orderId), any());
		verify(aiService, never()).classify(any());
	}

	@Test
	void returnsAnswerFromAuthorizedOrderFactsAndValidatedTopic() {
		UUID userId = UUID.randomUUID();
		UUID orderId = UUID.randomUUID();
		SupportAskRequest request = new SupportAskRequest(orderId, "What is my status?");
		OrderResponse order = new OrderResponse(
				orderId, userId, UUID.randomUUID(), OrderStatus.PLACED,
				1.0, 2.0, BigDecimal.TEN, OffsetDateTime.now(), OffsetDateTime.now(), List.of());
		SupportFacts facts = new SupportFacts(
				OrderStatus.PLACED, order.createdAt(), order.updatedAt(),
				false, null, null, List.of(), null, SupportFacts.DelayReason.UNKNOWN);
		when(orderService.getOrder(orderId, userId, UserRole.CUSTOMER)).thenReturn(order);
		when(toolService.collectFacts(orderId, order)).thenReturn(facts);
		when(aiService.classify(request.question())).thenReturn(SupportTopic.ORDER_STATUS);
		when(answerRenderer.render(SupportTopic.ORDER_STATUS, facts))
				.thenReturn("Your order's current status is PLACED.");
		SupportService service = new SupportService(
				orderService, toolService, aiService, answerRenderer);

		SupportAskResponse response = service.answer(userId, UserRole.CUSTOMER, request);

		assertThat(response.answer()).contains("PLACED");
		verify(toolService).collectFacts(orderId, order);
	}

	@Test
	void refusesRolesThatCannotUseCustomerSupport() {
		SupportService service = new SupportService(
				orderService, toolService, aiService, answerRenderer);

		assertThatThrownBy(() -> service.answer(
				UUID.randomUUID(), UserRole.RIDER,
				new SupportAskRequest(UUID.randomUUID(), "Where is my order?")))
				.isInstanceOf(AccessDeniedException.class);
	}
}
