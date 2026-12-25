package com.tomatolive.tracking;

import com.tomatolive.auth.entity.UserRole;
import com.tomatolive.order.entity.OrderStatus;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;

import java.time.Duration;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrderTrackingServiceTests {
	@Mock
	private OrderTrackingSnapshotService snapshotService;

	@Test
	void sendsAnInitialSnapshotOnlyAfterAccessWasAuthorized() {
		UUID orderId = UUID.randomUUID();
		UUID customerId = UUID.randomUUID();
		OrderTrackingSnapshot snapshot =
				new OrderTrackingSnapshot(OrderStatus.READY, null, null);
		when(snapshotService.getAuthorizedSnapshot(orderId, customerId, UserRole.CUSTOMER))
				.thenReturn(snapshot, snapshot);
		OrderTrackingHub hub = new OrderTrackingHub();
		OrderTrackingService service = service(hub);

		assertThat(service.openStream(orderId, customerId, UserRole.CUSTOMER)).isNotNull();

		assertThat(hub.subscriberCount(orderId)).isEqualTo(1);
		verify(snapshotService, org.mockito.Mockito.times(2))
				.getAuthorizedSnapshot(orderId, customerId, UserRole.CUSTOMER);
	}

	@Test
	void closesImmediatelyWhenTheCurrentOrderIsTerminal() {
		UUID orderId = UUID.randomUUID();
		UUID customerId = UUID.randomUUID();
		OrderTrackingSnapshot delivered =
				new OrderTrackingSnapshot(OrderStatus.DELIVERED, null, null);
		when(snapshotService.getAuthorizedSnapshot(orderId, customerId, UserRole.CUSTOMER))
				.thenReturn(delivered, delivered);
		OrderTrackingHub hub = new OrderTrackingHub();

		service(hub).openStream(orderId, customerId, UserRole.CUSTOMER);

		assertThat(hub.subscriberCount(orderId)).isZero();
	}

	@Test
	void neverRegistersAStreamWhenInitialAuthorizationFails() {
		UUID orderId = UUID.randomUUID();
		UUID customerId = UUID.randomUUID();
		when(snapshotService.getAuthorizedSnapshot(orderId, customerId, UserRole.CUSTOMER))
				.thenThrow(new AccessDeniedException("Forbidden."));
		OrderTrackingHub hub = new OrderTrackingHub();

		assertThatThrownBy(() ->
				service(hub).openStream(orderId, customerId, UserRole.CUSTOMER))
				.isInstanceOf(AccessDeniedException.class);

		assertThat(hub.subscriberCount(orderId)).isZero();
	}

	private OrderTrackingService service(OrderTrackingHub hub) {
		return new OrderTrackingService(
				snapshotService,
				hub,
				new TrackingProperties(Duration.ofSeconds(1), Duration.ofMinutes(1)));
	}
}
