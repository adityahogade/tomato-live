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
import com.tomatolive.order.dto.OrderItemResponse;
import com.tomatolive.order.dto.OrderResponse;
import com.tomatolive.order.entity.CustomerOrder;
import com.tomatolive.order.entity.OrderEvent;
import com.tomatolive.order.entity.OrderItem;
import com.tomatolive.order.entity.OrderStatus;
import com.tomatolive.order.exception.IdempotencyConflictException;
import com.tomatolive.order.exception.InvalidOrderRequestException;
import com.tomatolive.order.exception.OrderConflictException;
import com.tomatolive.order.exception.OrderNotFoundException;
import com.tomatolive.order.exception.RestaurantNotFoundException;
import com.tomatolive.order.repository.CustomerOrderRepository;
import com.tomatolive.order.repository.OrderEventRepository;
import com.tomatolive.order.repository.OrderItemRepository;
import com.tomatolive.restaurant.entity.Restaurant;
import com.tomatolive.restaurant.repository.RestaurantRepository;
import com.tomatolive.tracking.TrackingEvent;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class OrderService {
	private static final int CREATED_STATUS = 201;

	private final CustomerOrderRepository orderRepository;
	private final OrderItemRepository orderItemRepository;
	private final OrderEventRepository orderEventRepository;
	private final RestaurantRepository restaurantRepository;
	private final UserRepository userRepository;
	private final IdempotencyRecordRepository idempotencyRecordRepository;
	private final OutboxEventRepository outboxEventRepository;
	private final ApplicationEventPublisher eventPublisher;

	@Transactional
	public OrderResponse createOrder(UUID customerId, String idempotencyKey, CreateOrderRequest request) {
		if (idempotencyKey == null || idempotencyKey.isBlank()) {
			throw new InvalidOrderRequestException();
		}

		String key = idempotencyKey.trim();
		String requestHash = requestHash(request);
		int reserved = idempotencyRecordRepository.reserveKey(key, customerId, requestHash);
		IdempotencyRecord idempotencyRecord = idempotencyRecordRepository.findByIdempotencyKey(key)
				.orElseThrow(() -> new IllegalStateException("Idempotency reservation was not persisted."));

		if (reserved == 0) {
			return replayExistingResult(idempotencyRecord, customerId, requestHash);
		}

		Restaurant restaurant = restaurantRepository.findById(request.restaurantId())
				.orElseThrow(RestaurantNotFoundException::new);
		if (!Boolean.TRUE.equals(restaurant.getActive())) {
			throw new OrderConflictException("The restaurant is not accepting orders.");
		}

		BigDecimal totalAmount = request.items().stream()
				.map(item -> item.unitPrice().multiply(BigDecimal.valueOf(item.quantity())))
				.reduce(BigDecimal.ZERO, BigDecimal::add);

		CustomerOrder order = new CustomerOrder();
		order.setCustomer(userRepository.getReferenceById(customerId));
		order.setRestaurant(restaurant);
		order.setStatus(OrderStatus.PLACED);
		order.setDeliveryLatitude(request.deliveryLatitude());
		order.setDeliveryLongitude(request.deliveryLongitude());
		order.setTotalAmount(totalAmount);
		order = orderRepository.saveAndFlush(order);

		List<OrderItem> items = new ArrayList<>(request.items().size());
		for (OrderItemRequest itemRequest : request.items()) {
			OrderItem item = new OrderItem();
			item.setOrder(order);
			item.setItemName(itemRequest.itemName());
			item.setQuantity(itemRequest.quantity());
			item.setUnitPrice(itemRequest.unitPrice());
			items.add(item);
		}
		items = orderItemRepository.saveAllAndFlush(items);

		OrderEvent placedEvent = new OrderEvent();
		placedEvent.setOrder(order);
		placedEvent.setEventType("ORDER_PLACED");
		placedEvent.setToStatus(OrderStatus.PLACED.name());
		placedEvent.setEventData(Map.of("customerId", customerId.toString()));
		orderEventRepository.saveAndFlush(placedEvent);

		OrderResponse response = toResponse(order, items);
		idempotencyRecord.setResponseStatus(CREATED_STATUS);
		idempotencyRecord.setResponseBody(toStoredResponse(response));
		idempotencyRecordRepository.saveAndFlush(idempotencyRecord);
		return response;
	}

	@Transactional(readOnly = true)
	public OrderResponse getOrder(UUID orderId, UUID userId, UserRole role) {
		CustomerOrder order = orderRepository.findById(orderId)
				.orElseThrow(OrderNotFoundException::new);
		ensureCanView(order, userId, role);
		return toResponse(order, orderItemRepository.findByOrderId(orderId));
	}

	@Transactional
	public OrderResponse updateStatus(UUID orderId, UUID userId, UserRole role, OrderStatus requestedStatus) {
		CustomerOrder order = orderRepository.findByIdForUpdate(orderId)
				.orElseThrow(OrderNotFoundException::new);
		ensureCanUpdateStatus(order, userId, role, requestedStatus);

		OrderStatus previousStatus = order.getStatus();
		if (!isValidTransition(previousStatus, requestedStatus)) {
			throw new OrderConflictException("The requested status transition is not allowed.");
		}

		order.setStatus(requestedStatus);
		order = orderRepository.saveAndFlush(order);

		OrderEvent event = new OrderEvent();
		event.setOrder(order);
		event.setEventType("ORDER_STATUS_CHANGED");
		event.setFromStatus(previousStatus.name());
		event.setToStatus(requestedStatus.name());
		event.setEventData(Map.of(
				"actorId", userId.toString(),
				"actorRole", role.name()));
		orderEventRepository.saveAndFlush(event);

		if (requestedStatus == OrderStatus.READY) {
			saveReadyOutboxEvent(order);
		}
		eventPublisher.publishEvent(TrackingEvent.create(
				"ORDER_STATUS",
				order.getId(),
				Instant.now(),
				Map.of("status", order.getStatus().name())));

		return toResponse(order, orderItemRepository.findByOrderId(orderId));
	}

	private OrderResponse replayExistingResult(
			IdempotencyRecord record, UUID customerId, String requestHash) {
		if (!customerId.equals(record.getUser().getId())
				|| !requestHash.equals(record.getRequestHash())
				|| record.getResponseBody() == null
				|| !Integer.valueOf(CREATED_STATUS).equals(record.getResponseStatus())) {
			throw new IdempotencyConflictException();
		}
		return fromStoredResponse(record.getResponseBody());
	}

	private Map<String, Object> toStoredResponse(OrderResponse response) {
		List<Map<String, Object>> items = response.items().stream()
				.map(item -> Map.<String, Object>of(
						"id", item.id().toString(),
						"itemName", item.itemName(),
						"quantity", item.quantity(),
						"unitPrice", item.unitPrice()))
				.toList();
		return Map.of(
				"id", response.id().toString(),
				"customerId", response.customerId().toString(),
				"restaurantId", response.restaurantId().toString(),
				"status", response.status().name(),
				"deliveryLatitude", response.deliveryLatitude(),
				"deliveryLongitude", response.deliveryLongitude(),
				"totalAmount", response.totalAmount(),
				"createdAt", response.createdAt().toString(),
				"updatedAt", response.updatedAt().toString(),
				"items", items);
	}

	private OrderResponse fromStoredResponse(Map<String, Object> response) {
		Object rawItems = response.get("items");
		if (!(rawItems instanceof List<?> storedItems)) {
			throw new IllegalStateException("Stored idempotency response is invalid.");
		}
		List<OrderItemResponse> items = storedItems.stream()
				.map(this::fromStoredItem)
				.toList();
		return new OrderResponse(
				UUID.fromString(stringValue(response, "id")),
				UUID.fromString(stringValue(response, "customerId")),
				UUID.fromString(stringValue(response, "restaurantId")),
				OrderStatus.valueOf(stringValue(response, "status")),
				numberValue(response, "deliveryLatitude").doubleValue(),
				numberValue(response, "deliveryLongitude").doubleValue(),
				decimalValue(response, "totalAmount"),
				OffsetDateTime.parse(stringValue(response, "createdAt")),
				OffsetDateTime.parse(stringValue(response, "updatedAt")),
				items);
	}

	private OrderItemResponse fromStoredItem(Object value) {
		if (!(value instanceof Map<?, ?> item)) {
			throw new IllegalStateException("Stored idempotency response item is invalid.");
		}
		Object id = item.get("id");
		Object itemName = item.get("itemName");
		Object quantity = item.get("quantity");
		Object unitPrice = item.get("unitPrice");
		if (!(id instanceof String storedId)
				|| !(itemName instanceof String storedName)
				|| !(quantity instanceof Number storedQuantity)
				|| !(unitPrice instanceof Number storedUnitPrice)) {
			throw new IllegalStateException("Stored idempotency response item is invalid.");
		}
		return new OrderItemResponse(
				UUID.fromString(storedId),
				storedName,
				storedQuantity.intValue(),
				new BigDecimal(storedUnitPrice.toString()));
	}

	private String stringValue(Map<String, Object> values, String key) {
		Object value = values.get(key);
		if (!(value instanceof String text)) {
			throw new IllegalStateException("Stored idempotency response is invalid.");
		}
		return text;
	}

	private Number numberValue(Map<String, Object> values, String key) {
		Object value = values.get(key);
		if (!(value instanceof Number number)) {
			throw new IllegalStateException("Stored idempotency response is invalid.");
		}
		return number;
	}

	private BigDecimal decimalValue(Map<String, Object> values, String key) {
		return new BigDecimal(numberValue(values, key).toString());
	}

	private String requestHash(CreateOrderRequest request) {
		StringBuilder canonical = new StringBuilder()
				.append(request.restaurantId()).append('\n')
				.append(Double.toString(request.deliveryLatitude())).append('\n')
				.append(Double.toString(request.deliveryLongitude())).append('\n')
				.append(request.items().size()).append('\n');
		for (OrderItemRequest item : request.items()) {
			String name = item.itemName();
			canonical.append(name.length()).append(':').append(name).append('|')
					.append(item.quantity()).append('|')
					.append(item.unitPrice().stripTrailingZeros().toPlainString()).append('\n');
		}
		try {
			byte[] digest = MessageDigest.getInstance("SHA-256")
					.digest(canonical.toString().getBytes(StandardCharsets.UTF_8));
			return HexFormat.of().formatHex(digest);
		} catch (NoSuchAlgorithmException exception) {
			throw new IllegalStateException("SHA-256 is not available.", exception);
		}
	}

	private void ensureCanView(CustomerOrder order, UUID userId, UserRole role) {
		boolean allowed = switch (role) {
			case CUSTOMER -> userId.equals(order.getCustomer().getId());
			case RESTAURANT -> userId.equals(order.getRestaurant().getUser().getId());
			case RIDER -> order.getAssignedRider() != null
					&& userId.equals(order.getAssignedRider().getUser().getId());
			case ADMIN -> true;
		};
		if (!allowed) {
			throw new AccessDeniedException("Forbidden.");
		}
	}

	private void ensureCanUpdateStatus(
			CustomerOrder order, UUID userId, UserRole role, OrderStatus requestedStatus) {
		if (requestedStatus == null) {
			throw new InvalidOrderRequestException();
		}
		boolean allowed = switch (role) {
			case CUSTOMER -> {
				if (!userId.equals(order.getCustomer().getId())
						|| requestedStatus != OrderStatus.CANCELLED) {
					yield false;
				}
				if (order.getStatus() != OrderStatus.PLACED) {
					throw new OrderConflictException("The order can no longer be cancelled by the customer.");
				}
				yield true;
			}
			case RESTAURANT -> (requestedStatus == OrderStatus.ACCEPTED
					|| requestedStatus == OrderStatus.READY)
					&& userId.equals(order.getRestaurant().getUser().getId());
			case RIDER -> (requestedStatus == OrderStatus.PICKED_UP
					|| requestedStatus == OrderStatus.DELIVERED)
					&& order.getAssignedRider() != null
					&& userId.equals(order.getAssignedRider().getUser().getId());
			case ADMIN -> true;
		};
		if (!allowed) {
			throw new AccessDeniedException("Forbidden.");
		}
	}

	private boolean isValidTransition(OrderStatus current, OrderStatus requested) {
		if (current == null || requested == null || current == requested) {
			return false;
		}
		if (requested == OrderStatus.CANCELLED) {
			return current != OrderStatus.DELIVERED && current != OrderStatus.CANCELLED;
		}
		return switch (current) {
			case PLACED -> requested == OrderStatus.ACCEPTED;
			case ACCEPTED -> requested == OrderStatus.READY;
			case READY -> requested == OrderStatus.PICKED_UP;
			case PICKED_UP -> requested == OrderStatus.DELIVERED;
			case DELIVERED, CANCELLED -> false;
		};
	}

	private void saveReadyOutboxEvent(CustomerOrder order) {
		Restaurant restaurant = order.getRestaurant();
		OutboxEvent outboxEvent = new OutboxEvent();
		outboxEvent.setAggregateType("ORDER");
		outboxEvent.setAggregateId(order.getId());
		outboxEvent.setEventType("ORDER_READY");
		outboxEvent.setPayload(Map.of(
				"orderId", order.getId().toString(),
				"restaurantId", restaurant.getId().toString(),
				"pickupLatitude", restaurant.getLatitude(),
				"pickupLongitude", restaurant.getLongitude(),
				"deliveryLatitude", order.getDeliveryLatitude(),
				"deliveryLongitude", order.getDeliveryLongitude(),
				"totalAmount", order.getTotalAmount(),
				"readyAt", OffsetDateTime.now(ZoneOffset.UTC).toString()));
		outboxEventRepository.save(outboxEvent);
	}

	private OrderResponse toResponse(CustomerOrder order, List<OrderItem> items) {
		List<OrderItemResponse> itemResponses = items.stream()
				.map(item -> new OrderItemResponse(
						item.getId(),
						item.getItemName(),
						item.getQuantity(),
						item.getUnitPrice()))
				.toList();
		return new OrderResponse(
				order.getId(),
				order.getCustomer().getId(),
				order.getRestaurant().getId(),
				order.getStatus(),
				order.getDeliveryLatitude(),
				order.getDeliveryLongitude(),
				order.getTotalAmount(),
				order.getCreatedAt(),
				order.getUpdatedAt(),
				itemResponses);
	}
}
