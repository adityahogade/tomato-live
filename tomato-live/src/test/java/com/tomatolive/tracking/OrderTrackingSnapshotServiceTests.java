package com.tomatolive.tracking;

import com.tomatolive.auth.entity.UserRole;
import com.tomatolive.dispatch.repository.AssignmentRepository;
import com.tomatolive.order.dto.OrderResponse;
import com.tomatolive.order.entity.OrderStatus;
import com.tomatolive.order.service.OrderService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrderTrackingSnapshotServiceTests {
	@Mock
	private OrderService orderService;
	@Mock
	private AssignmentRepository assignmentRepository;

	@Test
	void authorizesThroughTheExistingOrderServiceAndReturnsOnlyCurrentAssignmentIds() {
		UUID orderId = UUID.randomUUID();
		UUID customerId = UUID.randomUUID();
		OrderResponse response = new OrderResponse(
				orderId, customerId, UUID.randomUUID(), OrderStatus.READY,
				null, null, null, null, null, List.of());
		when(orderService.getOrder(orderId, customerId, UserRole.CUSTOMER)).thenReturn(response);
		when(assignmentRepository.findByOrderIdAndReleasedAtIsNull(orderId))
				.thenReturn(java.util.Optional.empty());

		OrderTrackingSnapshot snapshot = new OrderTrackingSnapshotService(
				orderService, assignmentRepository)
				.getAuthorizedSnapshot(orderId, customerId, UserRole.CUSTOMER);

		assertThat(snapshot.status()).isEqualTo(OrderStatus.READY);
		assertThat(snapshot.assignmentId()).isNull();
		assertThat(snapshot.riderId()).isNull();
		verify(orderService).getOrder(orderId, customerId, UserRole.CUSTOMER);
	}
}
