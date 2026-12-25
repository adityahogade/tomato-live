package com.tomatolive.tracking;

import com.tomatolive.auth.entity.UserRole;
import com.tomatolive.dispatch.entity.Assignment;
import com.tomatolive.dispatch.repository.AssignmentRepository;
import com.tomatolive.order.dto.OrderResponse;
import com.tomatolive.order.service.OrderService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
@RequiredArgsConstructor
public class OrderTrackingSnapshotService {
	private final OrderService orderService;
	private final AssignmentRepository assignmentRepository;

	@Transactional(readOnly = true)
	public OrderTrackingSnapshot getAuthorizedSnapshot(UUID orderId, UUID userId, UserRole role) {
		OrderResponse order = orderService.getOrder(orderId, userId, role);
		Assignment assignment = assignmentRepository
				.findByOrderIdAndReleasedAtIsNull(orderId)
				.orElse(null);
		return new OrderTrackingSnapshot(
				order.status(),
				assignment == null ? null : assignment.getId(),
				assignment == null ? null : assignment.getRider().getId());
	}
}
