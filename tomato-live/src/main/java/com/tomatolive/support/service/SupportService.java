package com.tomatolive.support.service;

import com.tomatolive.auth.entity.UserRole;
import com.tomatolive.order.exception.OrderNotFoundException;
import com.tomatolive.order.service.OrderService;
import com.tomatolive.support.dto.SupportAskRequest;
import com.tomatolive.support.dto.SupportAskResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
@RequiredArgsConstructor
public class SupportService {
	private final OrderService orderService;
	private final SupportToolService toolService;
	private final SupportAiService aiService;
	private final SupportAnswerRenderer answerRenderer;

	@Transactional(readOnly = true)
	public SupportAskResponse answer(UUID userId, UserRole role, SupportAskRequest request) {
		if (role != UserRole.CUSTOMER && role != UserRole.ADMIN) {
			throw new AccessDeniedException("Forbidden.");
		}
		var order = getAuthorizedOrder(userId, role, request.orderId());
		SupportFacts facts = toolService.collectFacts(request.orderId(), order);
		SupportTopic topic = aiService.classify(request.question());
		return new SupportAskResponse(answerRenderer.render(topic, facts));
	}

	private com.tomatolive.order.dto.OrderResponse getAuthorizedOrder(
			UUID userId, UserRole role, UUID orderId) {
		try {
			return orderService.getOrder(orderId, userId, role);
		} catch (AccessDeniedException exception) {
			throw new OrderNotFoundException();
		}
	}
}
