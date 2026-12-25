package com.tomatolive.dispatch.service;

import com.tomatolive.dispatch.service.DispatchService.DispatchOutcome;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
@RequiredArgsConstructor
public class ReadyOrderRedispatchWorker {
	private final DispatchService dispatchService;

	@Transactional
	public DispatchOutcome redispatch(UUID orderId) {
		return dispatchService.dispatchReadyOrder(orderId);
	}
}
