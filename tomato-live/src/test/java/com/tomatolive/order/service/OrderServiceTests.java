package com.tomatolive.order.service;

import com.tomatolive.auth.entity.User;
import com.tomatolive.auth.entity.UserRole;
import com.tomatolive.auth.repository.UserRepository;
import com.tomatolive.common.entity.IdempotencyRecord;
import com.tomatolive.common.entity.OutboxEvent;
import com.tomatolive.common.repository.IdempotencyRecordRepository;
import com.tomatolive.common.repository.OutboxEventRepository;
import com.tomatolive.order.dto.CreateOrderRequest;
import com.tomatolive.order.dto.OrderItemRequest;
import com.tomatolive.order.dto.OrderResponse;
import com.tomatolive.order.entity.CustomerOrder;
import com.tomatolive.order.entity.OrderEvent;
import com.tomatolive.order.entity.OrderStatus;
import com.tomatolive.order.exception.IdempotencyConflictException;
import com.tomatolive.order.exception.InvalidOrderRequestException;
import com.tomatolive.order.exception.OrderConflictException;
import com.tomatolive.order.exception.RestaurantNotFoundException;
import com.tomatolive.order.repository.CustomerOrderRepository;
import com.tomatolive.order.repository.OrderEventRepository;
import com.tomatolive.order.repository.OrderItemRepository;
import com.tomatolive.restaurant.entity.Restaurant;
import com.tomatolive.restaurant.repository.RestaurantRepository;
import com.tomatolive.tracking.TrackingEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.doReturn;

@ExtendWith(MockitoExtension.class)
class OrderServiceTests {
	@Mock
	private CustomerOrderRepository orderRepository;
	@Mock
	private OrderItemRepository orderItemRepository;
	@Mock
	private OrderEventRepository orderEventRepository;
	@Mock
	private RestaurantRepository restaurantRepository;
	@Mock
	private UserRepository userRepository;
	@Mock
	private IdempotencyRecordRepository idempotencyRecordRepository;
	@Mock
	private OutboxEventRepository outboxEventRepository;
	@Mock
	private ApplicationEventPublisher eventPublisher;

	private OrderService service;
	private User customer;
	private Restaurant restaurant;
	private IdempotencyRecord idempotencyRecord;

	@BeforeEach
	void setUp() {
		service = new OrderService(
				orderRepository,
				orderItemRepository,
				orderEventRepository,
				restaurantRepository,
				userRepository,
				idempotencyRecordRepository,
				outboxEventRepository,
				eventPublisher);
		customer = user(UserRole.CUSTOMER);
		restaurant = restaurant(user(UserRole.RESTAURANT));
		idempotencyRecord = new IdempotencyRecord();
		idempotencyRecord.setUser(customer);
	}

	@Test
	void createsOrderCalculatingTotalAndStoresItsIdempotentResponse() {
		prepareCreation();

		OrderResponse response = service.createOrder(customer.getId(), "create-key", request());

		assertThat(response.status()).isEqualTo(OrderStatus.PLACED);
		assertThat(response.totalAmount()).isEqualByComparingTo("240.00");
		assertThat(response.items()).hasSize(1);
		assertThat(response.customerId()).isEqualTo(customer.getId());
		ArgumentCaptor<CustomerOrder> orderCaptor = ArgumentCaptor.forClass(CustomerOrder.class);
		verify(orderRepository).saveAndFlush(orderCaptor.capture());
		assertThat(orderCaptor.getValue().getTotalAmount()).isEqualByComparingTo("240.00");
		ArgumentCaptor<OrderEvent> eventCaptor = ArgumentCaptor.forClass(OrderEvent.class);
		verify(orderEventRepository).saveAndFlush(eventCaptor.capture());
		assertThat(eventCaptor.getValue().getEventType()).isEqualTo("ORDER_PLACED");
		assertThat(idempotencyRecord.getResponseStatus()).isEqualTo(201);
		assertThat(idempotencyRecord.getResponseBody()).containsKey("id");
	}

	@Test
	void replaysIdenticalRequestWithoutCreatingAnotherOrder() {
		prepareCreation();

		OrderResponse initial = service.createOrder(customer.getId(), "same-key", request());
		ArgumentCaptor<String> hashCaptor = ArgumentCaptor.forClass(String.class);
		verify(idempotencyRecordRepository).reserveKey(
				eq("same-key"), eq(customer.getId()), hashCaptor.capture());
		idempotencyRecord.setRequestHash(hashCaptor.getValue());
		doReturn(0).when(idempotencyRecordRepository)
				.reserveKey(anyString(), eq(customer.getId()), anyString());
		OrderResponse replay = service.createOrder(customer.getId(), "same-key", request());

		assertThat(replay).isEqualTo(initial);
		verify(orderRepository).saveAndFlush(any(CustomerOrder.class));
		verify(orderEventRepository).saveAndFlush(any(OrderEvent.class));
	}

	@Test
	void rejectsReuseOfKeyForDifferentRequest() {
		idempotencyRecord.setRequestHash("different-request-hash");
		when(idempotencyRecordRepository.reserveKey(anyString(), eq(customer.getId()), anyString()))
				.thenReturn(0);
		when(idempotencyRecordRepository.findByIdempotencyKey("shared-key"))
				.thenReturn(Optional.of(idempotencyRecord));

		assertThatThrownBy(() -> service.createOrder(customer.getId(), "shared-key", request()))
				.isInstanceOf(IdempotencyConflictException.class);
		verify(orderRepository, never()).saveAndFlush(any(CustomerOrder.class));
	}

	@Test
	void rejectsReuseOfKeyByAnotherUser() {
		idempotencyRecord.setRequestHash("matching-hash-is-not-enough");
		when(idempotencyRecordRepository.findByIdempotencyKey("shared-key"))
				.thenReturn(Optional.of(idempotencyRecord));

		assertThatThrownBy(() -> service.createOrder(UUID.randomUUID(), "shared-key", request()))
				.isInstanceOf(IdempotencyConflictException.class);
	}

	@Test
	void rejectsMissingOrBlankIdempotencyKey() {
		assertThatThrownBy(() -> service.createOrder(customer.getId(), " ", request()))
				.isInstanceOf(InvalidOrderRequestException.class);
		verify(idempotencyRecordRepository, never())
				.reserveKey(anyString(), any(UUID.class), anyString());
	}

	@Test
	void rejectsUnknownOrInactiveRestaurant() {
		when(idempotencyRecordRepository.reserveKey(anyString(), eq(customer.getId()), anyString()))
				.thenReturn(1);
		when(idempotencyRecordRepository.findByIdempotencyKey("unknown-restaurant"))
				.thenReturn(Optional.of(idempotencyRecord));
		when(restaurantRepository.findById(restaurant.getId())).thenReturn(Optional.empty());

		assertThatThrownBy(() -> service.createOrder(
				customer.getId(), "unknown-restaurant", request()))
				.isInstanceOf(RestaurantNotFoundException.class);

		when(idempotencyRecordRepository.findByIdempotencyKey("inactive-restaurant"))
				.thenReturn(Optional.of(idempotencyRecord));
		restaurant.setActive(false);
		when(restaurantRepository.findById(restaurant.getId())).thenReturn(Optional.of(restaurant));

		assertThatThrownBy(() -> service.createOrder(
				customer.getId(), "inactive-restaurant", request()))
				.isInstanceOf(OrderConflictException.class);
	}

	@Test
	void deniesReadingAnotherCustomersOrder() {
		CustomerOrder order = order(OrderStatus.PLACED);
		when(orderRepository.findById(order.getId())).thenReturn(Optional.of(order));

		assertThatThrownBy(() -> service.getOrder(
				order.getId(), UUID.randomUUID(), UserRole.CUSTOMER))
				.isInstanceOf(AccessDeniedException.class);
	}

	@Test
	void restaurantCanAdvanceOrderAndReadyTransitionWritesOutboxEvent() {
		User restaurantUser = restaurant.getUser();
		CustomerOrder order = order(OrderStatus.ACCEPTED);
		when(orderRepository.findByIdForUpdate(order.getId())).thenReturn(Optional.of(order));
		when(orderRepository.saveAndFlush(order)).thenReturn(order);
		when(orderItemRepository.findByOrderId(order.getId())).thenReturn(List.of());

		OrderResponse response = service.updateStatus(
				order.getId(), restaurantUser.getId(), UserRole.RESTAURANT, OrderStatus.READY);

		assertThat(response.status()).isEqualTo(OrderStatus.READY);
		ArgumentCaptor<TrackingEvent> trackingCaptor = ArgumentCaptor.forClass(TrackingEvent.class);
		verify(eventPublisher).publishEvent(trackingCaptor.capture());
		assertThat(trackingCaptor.getValue().event()).isEqualTo("ORDER_STATUS");
		assertThat(trackingCaptor.getValue().order_id()).isEqualTo(order.getId());
		assertThat(trackingCaptor.getValue().data()).containsEntry("status", "READY");
		ArgumentCaptor<OrderEvent> eventCaptor = ArgumentCaptor.forClass(OrderEvent.class);
		verify(orderEventRepository).saveAndFlush(eventCaptor.capture());
		assertThat(eventCaptor.getValue().getFromStatus()).isEqualTo("ACCEPTED");
		assertThat(eventCaptor.getValue().getToStatus()).isEqualTo("READY");
		ArgumentCaptor<OutboxEvent> outboxCaptor = ArgumentCaptor.forClass(OutboxEvent.class);
		verify(outboxEventRepository).save(outboxCaptor.capture());
		assertThat(outboxCaptor.getValue().getAggregateType()).isEqualTo("ORDER");
		assertThat(outboxCaptor.getValue().getAggregateId()).isEqualTo(order.getId());
		assertThat(outboxCaptor.getValue().getEventType()).isEqualTo("ORDER_READY");
		assertThat(outboxCaptor.getValue().getPayload())
				.containsKeys("pickupLatitude", "pickupLongitude", "deliveryLatitude", "deliveryLongitude");
	}

	@Test
	void rejectsInvalidTransitionAndUnauthorizedRole() {
		CustomerOrder order = order(OrderStatus.ACCEPTED);
		when(orderRepository.findByIdForUpdate(order.getId())).thenReturn(Optional.of(order));

		assertThatThrownBy(() -> service.updateStatus(
				order.getId(), UUID.randomUUID(), UserRole.ADMIN, OrderStatus.DELIVERED))
				.isInstanceOf(OrderConflictException.class);

		assertThatThrownBy(() -> service.updateStatus(
				order.getId(), customer.getId(), UserRole.CUSTOMER, OrderStatus.READY))
				.isInstanceOf(AccessDeniedException.class);
		verify(outboxEventRepository, never()).save(any(OutboxEvent.class));
	}

	@Test
	void customerCanCancelOnlyTheirPlacedOrder() {
		CustomerOrder order = order(OrderStatus.PLACED);
		when(orderRepository.findByIdForUpdate(order.getId())).thenReturn(Optional.of(order));
		when(orderRepository.saveAndFlush(order)).thenReturn(order);
		when(orderItemRepository.findByOrderId(order.getId())).thenReturn(List.of());

		OrderResponse response = service.updateStatus(
				order.getId(), customer.getId(), UserRole.CUSTOMER, OrderStatus.CANCELLED);

		assertThat(response.status()).isEqualTo(OrderStatus.CANCELLED);
		verify(outboxEventRepository, never()).save(any(OutboxEvent.class));
	}

	@Test
	void customerCannotCancelAnOrderAfterItHasBeenAccepted() {
		CustomerOrder order = order(OrderStatus.ACCEPTED);
		when(orderRepository.findByIdForUpdate(order.getId())).thenReturn(Optional.of(order));

		assertThatThrownBy(() -> service.updateStatus(
				order.getId(), customer.getId(), UserRole.CUSTOMER, OrderStatus.CANCELLED))
				.isInstanceOf(OrderConflictException.class);
	}

	@Test
	void propagatesPersistenceFailureInsideTransactionalCreateOperation() throws Exception {
		prepareCreation();
		when(orderEventRepository.saveAndFlush(any(OrderEvent.class)))
				.thenThrow(new IllegalStateException("test persistence failure"));

		assertThatThrownBy(() -> service.createOrder(customer.getId(), "rollback-key", request()))
				.isInstanceOf(IllegalStateException.class);
		verify(idempotencyRecordRepository, never()).saveAndFlush(any(IdempotencyRecord.class));
		assertThat(OrderService.class
				.getMethod("createOrder", UUID.class, String.class, CreateOrderRequest.class)
				.getAnnotation(Transactional.class)).isNotNull();
	}

	private void prepareCreation() {
		when(idempotencyRecordRepository.reserveKey(anyString(), eq(customer.getId()), anyString()))
				.thenAnswer(invocation -> {
					idempotencyRecord.setRequestHash(invocation.getArgument(2));
					return 1;
				});
		when(idempotencyRecordRepository.findByIdempotencyKey(anyString()))
				.thenReturn(Optional.of(idempotencyRecord));
		when(restaurantRepository.findById(restaurant.getId())).thenReturn(Optional.of(restaurant));
		when(userRepository.getReferenceById(customer.getId())).thenReturn(customer);
		when(orderRepository.saveAndFlush(any(CustomerOrder.class))).thenAnswer(invocation -> {
			CustomerOrder order = invocation.getArgument(0);
			order.setId(UUID.randomUUID());
			order.setCreatedAt(OffsetDateTime.now());
			order.setUpdatedAt(order.getCreatedAt());
			return order;
		});
		when(orderItemRepository.saveAllAndFlush(any())).thenAnswer(invocation -> {
			List<?> savedItems = invocation.getArgument(0);
			for (Object item : savedItems) {
				((com.tomatolive.order.entity.OrderItem) item).setId(UUID.randomUUID());
			}
			return new ArrayList<>(savedItems);
		});
	}

	private CreateOrderRequest request() {
		return new CreateOrderRequest(
				restaurant.getId(),
				16.705,
				74.2433,
				List.of(new OrderItemRequest("Veg Meal", 2, new BigDecimal("120.00"))));
	}

	private CustomerOrder order(OrderStatus status) {
		CustomerOrder order = new CustomerOrder();
		order.setId(UUID.randomUUID());
		order.setCustomer(customer);
		order.setRestaurant(restaurant);
		order.setStatus(status);
		order.setDeliveryLatitude(16.705);
		order.setDeliveryLongitude(74.2433);
		order.setTotalAmount(new BigDecimal("240.00"));
		order.setCreatedAt(OffsetDateTime.now());
		order.setUpdatedAt(order.getCreatedAt());
		return order;
	}

	private Restaurant restaurant(User restaurantUser) {
		Restaurant result = new Restaurant();
		result.setId(UUID.randomUUID());
		result.setUser(restaurantUser);
		result.setName("Test Restaurant");
		result.setLatitude(16.7);
		result.setLongitude(74.2);
		result.setActive(true);
		return result;
	}

	private User user(UserRole role) {
		User result = new User();
		result.setId(UUID.randomUUID());
		result.setEmail(role.name().toLowerCase() + "@example.invalid");
		result.setRole(role);
		result.setActive(true);
		return result;
	}
}
