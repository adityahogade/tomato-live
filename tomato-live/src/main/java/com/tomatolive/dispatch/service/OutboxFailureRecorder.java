package com.tomatolive.dispatch.service;

import com.tomatolive.common.repository.OutboxEventRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
@RequiredArgsConstructor
public class OutboxFailureRecorder {
	private final OutboxEventRepository outboxEventRepository;

	@Transactional(propagation = Propagation.REQUIRES_NEW)
	public void recordFailure(UUID eventId) {
		outboxEventRepository.incrementAttemptsIfUnpublished(eventId);
	}
}
