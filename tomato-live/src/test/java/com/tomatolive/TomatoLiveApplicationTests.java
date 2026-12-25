package com.tomatolive;

import com.tomatolive.auth.entity.User;
import com.tomatolive.auth.entity.UserRole;
import com.tomatolive.auth.repository.UserRepository;
import com.tomatolive.common.entity.OutboxEvent;
import com.tomatolive.common.repository.IdempotencyRecordRepository;
import com.tomatolive.common.repository.OutboxEventRepository;
import com.tomatolive.dispatch.entity.Assignment;
import com.tomatolive.dispatch.entity.DispatchOffer;
import com.tomatolive.dispatch.entity.DispatchOfferStatus;
import com.tomatolive.dispatch.repository.AssignmentRepository;
import com.tomatolive.dispatch.repository.DispatchOfferRepository;
import com.tomatolive.dispatch.service.DispatchService;
import com.tomatolive.dispatch.service.DispatchOutboxScheduler;
import com.tomatolive.dispatch.service.DispatchOutboxWorker;
import com.tomatolive.dispatch.service.OfferExpirationWorker;
import com.tomatolive.dispatch.service.ReadyOrderRedispatchScheduler;
import com.tomatolive.dispatch.service.ReadyOrderRedispatchWorker;
import com.tomatolive.order.entity.CustomerOrder;
import com.tomatolive.order.entity.OrderEvent;
import com.tomatolive.order.entity.OrderStatus;
import com.tomatolive.order.dto.CreateOrderRequest;
import com.tomatolive.order.dto.OrderItemRequest;
import com.tomatolive.order.repository.CustomerOrderRepository;
import com.tomatolive.order.repository.OrderEventRepository;
import com.tomatolive.order.service.OrderService;
import com.tomatolive.payment.entity.Payment;
import com.tomatolive.payment.entity.PaymentStatus;
import com.tomatolive.payment.exception.PaymentWebhookException;
import com.tomatolive.payment.repository.PaymentRepository;
import com.tomatolive.payment.repository.WebhookEventRepository;
import com.tomatolive.payment.service.PaymentWebhookService;
import com.tomatolive.restaurant.entity.Restaurant;
import com.tomatolive.restaurant.repository.RestaurantRepository;
import com.tomatolive.rider.entity.Rider;
import com.tomatolive.rider.repository.RiderRepository;
import com.tomatolive.rider.service.NearbyRiderService;
import com.tomatolive.rider.service.RiderOfferService;
import com.tomatolive.rider.service.RiderGeoService;
import com.tomatolive.tracking.TrackingEvent;
import com.tomatolive.tracking.TrackingRedisAdapter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;
import org.springframework.data.redis.connection.Message;
import org.springframework.data.redis.connection.MessageListener;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.Instant;
import java.nio.charset.StandardCharsets;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest
@AutoConfigureMockMvc
class TomatoLiveApplicationTests {
	private static final String TEST_PAYMENT_WEBHOOK_SECRET = UUID.randomUUID().toString();

	@Container
	static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine")
			.withDatabaseName("neondb")
			.withUsername("test")
			.withPassword("test")
			.withInitScript("test-schema.sql");

	@Container
	static final GenericContainer<?> redis = new GenericContainer<>(
			DockerImageName.parse("redis:7.4-alpine"))
			.withExposedPorts(6379);

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private OutboxEventRepository outboxEventRepository;

	@Autowired
	private IdempotencyRecordRepository idempotencyRecordRepository;

	@Autowired
	private CustomerOrderRepository customerOrderRepository;

	@Autowired
	private OrderEventRepository orderEventRepository;

	@Autowired
	private RestaurantRepository restaurantRepository;

	@Autowired
	private OrderService orderService;

	@Autowired
	private RiderRepository riderRepository;

	@Autowired
	private AssignmentRepository assignmentRepository;

	@Autowired
	private DispatchOfferRepository dispatchOfferRepository;

	@Autowired
	private RiderOfferService riderOfferService;

	@Autowired
	private OfferExpirationWorker offerExpirationWorker;

	@Autowired
	private DispatchOutboxWorker dispatchOutboxWorker;

	@Autowired
	private DispatchOutboxScheduler dispatchOutboxScheduler;

	@Autowired
	private ReadyOrderRedispatchScheduler readyOrderRedispatchScheduler;

	@Autowired
	private ReadyOrderRedispatchWorker readyOrderRedispatchWorker;

	@Autowired
	private PlatformTransactionManager transactionManager;

	@Autowired
	private NearbyRiderService nearbyRiderService;

	@Autowired
	private RiderGeoService riderGeoService;

	@Autowired
	private StringRedisTemplate redisTemplate;

	@Autowired
	private RedisConnectionFactory redisConnectionFactory;

	@Autowired
	private TrackingRedisAdapter trackingRedisAdapter;

	@Autowired
	private PaymentRepository paymentRepository;

	@Autowired
	private WebhookEventRepository webhookEventRepository;

	@Autowired
	private PaymentWebhookService paymentWebhookService;

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JwtEncoder jwtEncoder;

	@DynamicPropertySource
	static void configureDatabase(DynamicPropertyRegistry registry) {
		registry.add("spring.datasource.url", postgres::getJdbcUrl);
		registry.add("spring.datasource.username", postgres::getUsername);
		registry.add("spring.datasource.password", postgres::getPassword);
		registry.add("app.security.jwt.secret",
				() -> "test-only-secret-with-at-least-32-bytes");
		registry.add("PAYMENT_WEBHOOK_SECRET", () -> TEST_PAYMENT_WEBHOOK_SECRET);
		registry.add("REDIS_HOST", redis::getHost);
		registry.add("REDIS_PORT", () -> redis.getMappedPort(6379));
		registry.add("REDIS_USERNAME", () -> "");
		registry.add("REDIS_PASSWORD", () -> "");
		registry.add("spring.data.redis.ssl.enabled", () -> false);
		registry.add("app.dispatch.outbox-poll-interval", () -> "PT24H");
		registry.add("app.dispatch.outbox-batch-size", () -> 10);
		registry.add("app.dispatch.offer-expiration-interval", () -> "PT24H");
		registry.add("app.dispatch.redispatch-interval", () -> "PT24H");
		registry.add("app.dispatch.redispatch-batch-size", () -> 1000);
		registry.add("app.dispatch.unsupported-event-max-attempts", () -> 2);
	}

	@BeforeEach
	void clearRedisState() {
		redisTemplate.execute((RedisCallback<Void>) connection -> {
			connection.serverCommands().flushDb();
			return null;
		});
	}

	@Test
	void contextLoads() {
	}

	@Test
	void processesAValidSignedPaymentWebhookAndLeavesOrderStatusUnchanged() {
		CustomerOrder order = saveOrder(OrderStatus.PLACED);
		savePayment(order, new BigDecimal("50000"), PaymentStatus.PENDING);
		String eventId = "evt-success-" + UUID.randomUUID();
		String body = paymentWebhookBody(eventId, "payment.succeeded", order.getId(), 50_000);

		var response = processWebhook(body);

		assertThat(response.status()).isEqualTo("processed");
		assertThat(paymentRepository.findByOrderId(order.getId()))
				.isPresent()
				.get()
				.extracting(Payment::getStatus)
				.isEqualTo(PaymentStatus.SUCCEEDED);
		assertThat(customerOrderRepository.findById(order.getId()))
				.isPresent()
				.get()
				.extracting(CustomerOrder::getStatus)
				.isEqualTo(OrderStatus.PLACED);
		assertThat(webhookEventRepository.findByProviderEventId(eventId))
				.isPresent()
				.get()
				.extracting(event -> event.getProcessedAt())
				.isNotNull();
	}

	@Test
	void acceptsAValidSignedWebhookOverThePublicEndpointWithoutJwt() throws Exception {
		CustomerOrder order = saveOrder(OrderStatus.PLACED);
		savePayment(order, new BigDecimal("50000"), PaymentStatus.PENDING);
		String body = paymentWebhookBody(
				"evt-public-endpoint-" + UUID.randomUUID(),
				"payment.succeeded",
				order.getId(),
				50_000);
		byte[] rawBody = body.getBytes(StandardCharsets.UTF_8);

		mockMvc.perform(post("/api/payments/webhook")
						.header("X-Signature", paymentWebhookSignature(rawBody))
						.contentType(org.springframework.http.MediaType.APPLICATION_JSON)
						.content(rawBody))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("processed"));

		assertThat(paymentRepository.findByOrderId(order.getId()))
				.isPresent()
				.get()
				.extracting(Payment::getStatus)
				.isEqualTo(PaymentStatus.SUCCEEDED);
	}

	@Test
	void keepsOrderEndpointsProtectedWithoutJwt() throws Exception {
		mockMvc.perform(get("/api/orders/{id}", UUID.randomUUID()))
				.andExpect(status().isUnauthorized());
	}

	@Test
	void supportAnswerUsesPersistedOrderPaymentTimelineAndFreshRedisLocation() throws Exception {
		User customer = saveUser("support-customer");
		CustomerOrder order = saveOrder(customer, OrderStatus.PICKED_UP);
		savePayment(order, new BigDecimal("50000"), PaymentStatus.SUCCEEDED);
		OrderEvent event = new OrderEvent();
		event.setOrder(order);
		event.setEventType("ORDER_STATUS_CHANGED");
		event.setFromStatus("READY");
		event.setToStatus("PICKED_UP");
		event.setEventData(Map.of());
		orderEventRepository.saveAndFlush(event);

		Rider rider = saveRider("support-rider", true, true, 2);
		createActiveAssignment(order, rider);
		riderGeoService.updateLocation(rider.getId(), 18.123, 74.123);

		mockMvc.perform(post("/api/support/ask")
						.header("Authorization", "Bearer " + token(customer))
						.contentType(org.springframework.http.MediaType.APPLICATION_JSON)
						.content("{\"orderId\":\"%s\",\"question\":\"Where is my rider?\"}"
								.formatted(order.getId())))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.answer").value(
						org.hamcrest.Matchers.containsString("18.1229")))
				.andExpect(jsonPath("$.answer").value(
						org.hamcrest.Matchers.containsString("74.1229")));

		mockMvc.perform(post("/api/support/ask")
						.header("Authorization", "Bearer " + token(customer))
						.contentType(org.springframework.http.MediaType.APPLICATION_JSON)
						.content("{\"orderId\":\"%s\",\"question\":\"Has my payment completed?\"}"
								.formatted(order.getId())))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.answer").value(
						org.hamcrest.Matchers.containsString("SUCCEEDED")))
				.andExpect(jsonPath("$.answer").value(
						org.hamcrest.Matchers.containsString("50000")));

		mockMvc.perform(post("/api/support/ask")
						.header("Authorization", "Bearer " + token(customer))
						.contentType(org.springframework.http.MediaType.APPLICATION_JSON)
						.content("{\"orderId\":\"%s\",\"question\":\"Show my timeline\"}"
								.formatted(order.getId())))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.answer").value(
						org.hamcrest.Matchers.containsString("ORDER_STATUS_CHANGED")));

		mockMvc.perform(post("/api/support/ask")
						.header("Authorization", "Bearer " + token(customer))
						.contentType(org.springframework.http.MediaType.APPLICATION_JSON)
						.content("{\"orderId\":\"%s\",\"question\":\"Where is my order?\"}"
								.formatted(order.getId())))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.answer").value(
						org.hamcrest.Matchers.containsString("PICKED_UP")));
	}

	@Test
	void supportEndpointDoesNotConfirmAnotherCustomersOrder() throws Exception {
		User owner = saveUser("support-owner");
		User otherCustomer = saveUser("support-other-customer");
		CustomerOrder order = saveOrder(owner, OrderStatus.PLACED);

		mockMvc.perform(post("/api/support/ask")
						.header("Authorization", "Bearer " + token(otherCustomer))
						.contentType(org.springframework.http.MediaType.APPLICATION_JSON)
						.content("{\"orderId\":\"%s\",\"question\":\"What is the status?\"}"
								.formatted(order.getId())))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.error").value(
						"The requested resource was not found."));
	}

	@Test
	void duplicatePaymentWebhookDeliveryIsIdempotent() {
		CustomerOrder order = saveOrder(OrderStatus.PLACED);
		savePayment(order, new BigDecimal("50000"), PaymentStatus.PENDING);
		String eventId = "evt-duplicate-" + UUID.randomUUID();
		String body = paymentWebhookBody(eventId, "payment.succeeded", order.getId(), 50_000);

		assertThat(processWebhook(body).status()).isEqualTo("processed");
		assertThat(processWebhook(body).status()).isEqualTo("duplicate");

		assertThat(paymentRepository.findByOrderId(order.getId()))
				.isPresent()
				.get()
				.extracting(Payment::getStatus)
				.isEqualTo(PaymentStatus.SUCCEEDED);
		assertThat(webhookEventRepository.findByProviderEventId(eventId)).isPresent();
	}

	@Test
	void concurrentDuplicatePaymentWebhooksProcessExactlyOnce() throws Exception {
		CustomerOrder order = saveOrder(OrderStatus.PLACED);
		savePayment(order, new BigDecimal("50000"), PaymentStatus.PENDING);
		String eventId = "evt-concurrent-" + UUID.randomUUID();
		String body = paymentWebhookBody(eventId, "payment.succeeded", order.getId(), 50_000);

		List<String> results = runTogether(List.of(
				() -> processWebhook(body).status(),
				() -> processWebhook(body).status()));

		assertThat(results).containsExactlyInAnyOrder("processed", "duplicate");
		assertThat(paymentRepository.findByOrderId(order.getId()))
				.isPresent()
				.get()
				.extracting(Payment::getStatus)
				.isEqualTo(PaymentStatus.SUCCEEDED);
		assertThat(webhookEventRepository.findByProviderEventId(eventId)).isPresent();
	}

	@Test
	void rejectsUnknownOrderAndRollsBackWebhookEventInsert() {
		String eventId = "evt-unknown-order-" + UUID.randomUUID();
		String body = paymentWebhookBody(
				eventId, "payment.succeeded", UUID.randomUUID(), 50_000);

		assertWebhookRejected(body, org.springframework.http.HttpStatus.NOT_FOUND);

		assertThat(webhookEventRepository.findByProviderEventId(eventId)).isEmpty();
	}

	@Test
	void rejectsUnknownPaymentAndRollsBackWebhookEventInsert() {
		CustomerOrder order = saveOrder(OrderStatus.PLACED);
		String eventId = "evt-unknown-payment-" + UUID.randomUUID();
		String body = paymentWebhookBody(eventId, "payment.succeeded", order.getId(), 50_000);

		assertWebhookRejected(body, org.springframework.http.HttpStatus.NOT_FOUND);

		assertThat(webhookEventRepository.findByProviderEventId(eventId)).isEmpty();
	}

	@Test
	void rejectsAmountMismatchAndRollsBackWebhookEventInsert() {
		CustomerOrder order = saveOrder(OrderStatus.PLACED);
		savePayment(order, new BigDecimal("50000"), PaymentStatus.PENDING);
		String eventId = "evt-amount-mismatch-" + UUID.randomUUID();
		String body = paymentWebhookBody(eventId, "payment.succeeded", order.getId(), 49_999);

		assertWebhookRejected(body, org.springframework.http.HttpStatus.CONFLICT);

		assertThat(paymentRepository.findByOrderId(order.getId()))
				.isPresent()
				.get()
				.extracting(Payment::getStatus)
				.isEqualTo(PaymentStatus.PENDING);
		assertThat(webhookEventRepository.findByProviderEventId(eventId)).isEmpty();
	}

	@Test
	void rejectsAnAlreadySucceededPaymentAndRollsBackNewEvent() {
		CustomerOrder order = saveOrder(OrderStatus.PLACED);
		savePayment(order, new BigDecimal("50000"), PaymentStatus.SUCCEEDED);
		String eventId = "evt-already-succeeded-" + UUID.randomUUID();
		String body = paymentWebhookBody(eventId, "payment.succeeded", order.getId(), 50_000);

		assertWebhookRejected(body, org.springframework.http.HttpStatus.CONFLICT);

		assertThat(webhookEventRepository.findByProviderEventId(eventId)).isEmpty();
	}

	@Test
	void rejectsUnsupportedPaymentEventsWithoutRecordingThemAsProcessed() {
		CustomerOrder order = saveOrder(OrderStatus.PLACED);
		String eventId = "evt-unsupported-" + UUID.randomUUID();
		String body = paymentWebhookBody(eventId, "payment.failed", order.getId(), 50_000);

		assertWebhookRejected(body, org.springframework.http.HttpStatus.UNPROCESSABLE_ENTITY);

		assertThat(webhookEventRepository.findByProviderEventId(eventId)).isEmpty();
	}

	@Test
	void publishesTrackingEventsToASeparateRedisListenerInstance() throws Exception {
		CountDownLatch receivedEvent = new CountDownLatch(1);
		AtomicReference<String> receivedPayload = new AtomicReference<>();
		MessageListener secondInstanceListener = (Message message, byte[] pattern) -> {
			receivedPayload.set(new String(message.getBody(), StandardCharsets.UTF_8));
			receivedEvent.countDown();
		};
		RedisMessageListenerContainer secondInstance = new RedisMessageListenerContainer();
		secondInstance.setConnectionFactory(redisConnectionFactory);
		secondInstance.addMessageListener(
				secondInstanceListener, new ChannelTopic(TrackingRedisAdapter.CHANNEL));
		secondInstance.afterPropertiesSet();
		secondInstance.start();
		try {
			awaitActiveSubscription(secondInstance);
			UUID orderId = UUID.randomUUID();
			TrackingEvent event = TrackingEvent.create(
					"RIDER_LOCATION",
					orderId,
					Instant.now(),
					Map.of("latitude", 16.705, "longitude", 74.2433));

			trackingRedisAdapter.publishAfterCommit(event);

			assertThat(receivedEvent.await(5, TimeUnit.SECONDS)).isTrue();
			assertThat(receivedPayload.get())
					.contains("\"event\":\"RIDER_LOCATION\"")
					.contains("\"order_id\":\"" + orderId + "\"")
					.contains("\"latitude\":16.705")
					.contains("\"longitude\":74.2433");
		} finally {
			secondInstance.stop();
			secondInstance.destroy();
		}
	}

	@Test
	void persistsUuidAndJsonbValues() {
		User user = new User();
		user.setEmail("test@example.invalid");
		user.setPasswordHash("not-a-real-password");
		user.setRole(UserRole.CUSTOMER);
		User savedUser = userRepository.saveAndFlush(user);

		OutboxEvent event = new OutboxEvent();
		event.setAggregateType("TEST");
		event.setAggregateId(UUID.randomUUID());
		event.setEventType("TEST_EVENT");
		event.setPayload(Map.of("source", "integration-test", "count", 1));
		OutboxEvent savedEvent = outboxEventRepository.saveAndFlush(event);

		assertThat(userRepository.findById(savedUser.getId()))
				.isPresent()
				.get()
				.extracting(User::getId)
				.isEqualTo(savedUser.getId());
		assertThat(outboxEventRepository.findById(savedEvent.getId()))
				.isPresent()
				.get()
				.extracting(OutboxEvent::getPayload)
				.isEqualTo(Map.of("source", "integration-test", "count", 1));
	}

	@Test
	void createsAndReplaysAnOrderUsingPostgresJsonbIdempotencyStorage() {
		User customer = saveUser("customer");
		Restaurant restaurant = saveRestaurant();
		String key = "integration-" + UUID.randomUUID();
		long orderCountBefore = customerOrderRepository.count();
		CreateOrderRequest request = new CreateOrderRequest(
				restaurant.getId(),
				16.705,
				74.2433,
				List.of(new OrderItemRequest("Veg Meal", 2, new BigDecimal("120.00"))));

		var created = orderService.createOrder(customer.getId(), key, request);
		var replayed = orderService.createOrder(customer.getId(), key, request);

		assertThat(created.id()).isNotNull();
		assertThat(created.totalAmount()).isEqualByComparingTo("240.00");
		assertThat(replayed)
				.usingRecursiveComparison()
				.withComparatorForType(BigDecimal::compareTo, BigDecimal.class)
				.isEqualTo(created);
		assertThat(customerOrderRepository.count()).isEqualTo(orderCountBefore + 1);
		assertThat(idempotencyRecordRepository.findByIdempotencyKey(key))
				.isPresent()
				.get()
				.extracting(record -> record.getResponseStatus())
				.isEqualTo(201);
	}

	@Test
	void rollsBackTheOrderAndIdempotencyReservationWhenItemPersistenceFails() {
		User customer = saveUser("rollback-customer");
		Restaurant restaurant = saveRestaurant();
		String key = "rollback-" + UUID.randomUUID();
		long orderCountBefore = customerOrderRepository.count();
		CreateOrderRequest invalidRequest = new CreateOrderRequest(
				restaurant.getId(),
				16.705,
				74.2433,
				List.of(new OrderItemRequest("Invalid quantity", 0, BigDecimal.ONE)));

		assertThatThrownBy(() -> orderService.createOrder(customer.getId(), key, invalidRequest))
				.isInstanceOf(RuntimeException.class);

		assertThat(customerOrderRepository.count()).isEqualTo(orderCountBefore);
		assertThat(idempotencyRecordRepository.findByIdempotencyKey(key)).isEmpty();
	}

	@Test
	void concurrentDuplicateOrderRequestsCreateOnlyOneOrder() throws Exception {
		User customer = saveUser("concurrent-customer");
		Restaurant restaurant = saveRestaurant();
		String key = "concurrent-" + UUID.randomUUID();
		long orderCountBefore = customerOrderRepository.count();
		CreateOrderRequest request = new CreateOrderRequest(
				restaurant.getId(),
				16.705,
				74.2433,
				List.of(new OrderItemRequest("Veg Meal", 1, new BigDecimal("120.00"))));
		CountDownLatch ready = new CountDownLatch(2);
		CountDownLatch start = new CountDownLatch(1);
		ExecutorService executor = Executors.newFixedThreadPool(2);
		try {
			Callable<com.tomatolive.order.dto.OrderResponse> concurrentRequest = () -> {
				ready.countDown();
				if (!start.await(10, TimeUnit.SECONDS)) {
					throw new IllegalStateException("Concurrent request start timed out.");
				}
				return orderService.createOrder(customer.getId(), key, request);
			};
			Future<com.tomatolive.order.dto.OrderResponse> first = executor.submit(concurrentRequest);
			Future<com.tomatolive.order.dto.OrderResponse> second = executor.submit(concurrentRequest);
			assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
			start.countDown();

			var firstResponse = first.get(30, TimeUnit.SECONDS);
			var secondResponse = second.get(30, TimeUnit.SECONDS);

			assertThat(firstResponse.id()).isEqualTo(secondResponse.id());
			assertThat(customerOrderRepository.count()).isEqualTo(orderCountBefore + 1);
			assertThat(idempotencyRecordRepository.findByIdempotencyKey(key))
					.isPresent()
					.get()
					.extracting(record -> record.getResponseStatus())
					.isEqualTo(201);
		} finally {
			start.countDown();
			executor.shutdownNow();
		}
	}

	@Test
	void orderReadyEventCreatesNearestRidersPendingOffer() {
		markExistingOutboxEventsPublished();
		CustomerOrder order = saveOrder(OrderStatus.READY);
		Rider nearest = saveRider("dispatch-nearest", true, true, 2);
		Rider farther = saveRider("dispatch-farther", true, true, 2);
		riderGeoService.updateLocation(nearest.getId(), 16.7, 74.2);
		riderGeoService.updateLocation(farther.getId(), 16.701, 74.201);
		OutboxEvent event = saveReadyEvent(order);

		dispatchOutboxScheduler.poll();

		assertThat(dispatchOfferRepository.findByOrderIdAndStatusOrderByCreatedAtAsc(
				order.getId(), DispatchOfferStatus.PENDING))
				.singleElement()
				.satisfies(offer -> {
					assertThat(offer.getRider().getId()).isEqualTo(nearest.getId());
					assertThat(offer.getExpiresAt()).isEqualTo(offer.getCreatedAt().plusSeconds(30));
				});
		assertThat(customerOrderRepository.findById(order.getId()))
				.isPresent()
				.get()
				.extracting(CustomerOrder::getStatus)
				.isEqualTo(OrderStatus.READY);
		assertThat(customerOrderRepository.findById(order.getId()).orElseThrow().getAssignedRider())
				.isNull();
		assertThat(outboxEventRepository.findById(event.getId()).orElseThrow().getPublishedAt())
				.isNotNull();
	}

	@Test
	void doesNotCreateAnOfferForAnOrderThatIsNotReady() {
		markExistingOutboxEventsPublished();
		CustomerOrder order = saveOrder(OrderStatus.ACCEPTED);
		OutboxEvent event = saveReadyEvent(order);

		dispatchOutboxScheduler.poll();

		assertThat(dispatchOfferRepository.findByOrderIdAndStatusOrderByCreatedAtAsc(
				order.getId(), DispatchOfferStatus.PENDING)).isEmpty();
		assertThat(outboxEventRepository.findById(event.getId()).orElseThrow().getPublishedAt())
				.isNotNull();
	}

	@Test
	void duplicateReadyEventsCreateOnlyOnePendingOffer() {
		markExistingOutboxEventsPublished();
		CustomerOrder order = saveOrder(OrderStatus.READY);
		Rider rider = saveRider("duplicate-dispatch-rider", true, true, 2);
		riderGeoService.updateLocation(rider.getId(), 16.7, 74.2);
		OutboxEvent first = saveReadyEvent(order);
		OutboxEvent second = saveReadyEvent(order);

		dispatchOutboxScheduler.poll();

		assertThat(dispatchOfferRepository.findByOrderIdAndStatusOrderByCreatedAtAsc(
				order.getId(), DispatchOfferStatus.PENDING)).hasSize(1);
		assertThat(outboxEventRepository.findById(first.getId()).orElseThrow().getPublishedAt())
				.isNotNull();
		assertThat(outboxEventRepository.findById(second.getId()).orElseThrow().getPublishedAt())
				.isNotNull();
	}

	@Test
	void excludesUnavailableAndAtCapacityRiders() {
		markExistingOutboxEventsPublished();
		CustomerOrder order = saveOrder(OrderStatus.READY);
		Rider unavailable = saveRider("dispatch-unavailable", true, false, 2);
		Rider full = saveRider("dispatch-full", true, true, 1);
		Rider eligible = saveRider("dispatch-eligible", true, true, 2);
		createActiveAssignment(full);
		riderGeoService.updateLocation(unavailable.getId(), 16.7, 74.2);
		riderGeoService.updateLocation(full.getId(), 16.7001, 74.2001);
		riderGeoService.updateLocation(eligible.getId(), 16.701, 74.201);
		saveReadyEvent(order);

		dispatchOutboxScheduler.poll();

		assertThat(dispatchOfferRepository.findByOrderIdAndStatusOrderByCreatedAtAsc(
				order.getId(), DispatchOfferStatus.PENDING))
				.singleElement()
				.extracting(offer -> offer.getRider().getId())
				.isEqualTo(eligible.getId());
	}

	@Test
	void redispatchesReadyOrderAfterARiderBecomesAvailable() {
		markExistingOutboxEventsPublished();
		CustomerOrder order = saveOrder(OrderStatus.READY);
		OutboxEvent event = saveReadyEvent(order);

		dispatchOutboxScheduler.poll();

		assertThat(dispatchOfferRepository.findByOrderIdAndStatusOrderByCreatedAtAsc(
				order.getId(), DispatchOfferStatus.PENDING)).isEmpty();
		assertThat(customerOrderRepository.findById(order.getId()).orElseThrow().getAssignedRider())
				.isNull();
		assertThat(outboxEventRepository.findById(event.getId()).orElseThrow().getPublishedAt())
				.isNotNull();

		Rider rider = saveRider("dispatch-retry-rider", true, true, 2);
		riderGeoService.updateLocation(rider.getId(), 16.7, 74.2);

		readyOrderRedispatchScheduler.poll();

		assertThat(dispatchOfferRepository.findByOrderIdAndStatusOrderByCreatedAtAsc(
				order.getId(), DispatchOfferStatus.PENDING)).hasSize(1);
		assertThat(outboxEventRepository.findById(event.getId()).orElseThrow().getPublishedAt())
				.isNotNull();
	}

	@Test
	void failedEventDoesNotRollbackIndependentSuccessfulEvent() {
		markExistingOutboxEventsPublished();
		OutboxEvent failedEvent = saveReadyEvent(UUID.randomUUID());
		CustomerOrder order = saveOrder(OrderStatus.READY);
		Rider rider = saveRider("independent-dispatch-rider", true, true, 2);
		riderGeoService.updateLocation(rider.getId(), 16.7, 74.2);
		OutboxEvent successfulEvent = saveReadyEvent(order);

		dispatchOutboxScheduler.poll();

		OutboxEvent afterFailure = outboxEventRepository.findById(failedEvent.getId()).orElseThrow();
		assertThat(afterFailure.getPublishedAt()).isNull();
		assertThat(afterFailure.getAttempts()).isEqualTo(1);
		assertThat(outboxEventRepository.findById(successfulEvent.getId()).orElseThrow()
				.getPublishedAt()).isNotNull();
		assertThat(dispatchOfferRepository.findByOrderIdAndStatusOrderByCreatedAtAsc(
				order.getId(), DispatchOfferStatus.PENDING)).hasSize(1);
	}

	@Test
	void concurrentWorkersCreateOnlyOnePendingOfferForAnOrder() throws Exception {
		markExistingOutboxEventsPublished();
		CustomerOrder order = saveOrder(OrderStatus.READY);
		Rider rider = saveRider("concurrent-dispatch-rider", true, true, 2);
		riderGeoService.updateLocation(rider.getId(), 16.7, 74.2);
		saveReadyEvent(order);
		saveReadyEvent(order);
		CountDownLatch ready = new CountDownLatch(2);
		CountDownLatch start = new CountDownLatch(1);
		ExecutorService executor = Executors.newFixedThreadPool(2);
		try {
			Callable<UUID> processOne = () -> {
				ready.countDown();
				if (!start.await(10, TimeUnit.SECONDS)) {
					throw new IllegalStateException("Concurrent dispatch start timed out.");
				}
				return dispatchOutboxWorker.processNext(Set.of()).orElseThrow();
			};
			Future<UUID> first = executor.submit(processOne);
			Future<UUID> second = executor.submit(processOne);
			assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
			start.countDown();

			assertThat(first.get(30, TimeUnit.SECONDS)).isNotNull();
			assertThat(second.get(30, TimeUnit.SECONDS)).isNotNull();
			assertThat(dispatchOfferRepository.findByOrderIdAndStatusOrderByCreatedAtAsc(
					order.getId(), DispatchOfferStatus.PENDING)).hasSize(1);
		} finally {
			start.countDown();
			executor.shutdownNow();
		}
	}

	@Test
	void unsupportedOutboxEventIsExplicitlyParkedAfterRetries() {
		markExistingOutboxEventsPublished();
		OutboxEvent event = saveOutboxEvents(1).getFirst();

		dispatchOutboxScheduler.poll();

		OutboxEvent unsupported = outboxEventRepository.findById(event.getId()).orElseThrow();
		assertThat(unsupported.getPublishedAt()).isNull();
		assertThat(unsupported.getAttempts()).isEqualTo(1);

		dispatchOutboxScheduler.poll();

		unsupported = outboxEventRepository.findById(event.getId()).orElseThrow();
		assertThat(unsupported.getPublishedAt()).isNotNull();
		assertThat(unsupported.getAttempts()).isEqualTo(2);
		assertThat(unsupported.getEventType()).isEqualTo("OUTBOX_CLAIM_TEST");
	}

	@Test
	void redispatchQueryExcludesOrdersWithUnexpiredOffers() {
		CustomerOrder order = saveOrder(OrderStatus.READY);
		Rider rider = saveRider("active-offer-rider", true, true, 2);
		riderGeoService.updateLocation(rider.getId(), 16.7, 74.2);
		saveOffer(
				order,
				rider,
				DispatchOfferStatus.PENDING,
				OffsetDateTime.now().plusMinutes(5));

		readyOrderRedispatchScheduler.poll();

		assertThat(dispatchOfferRepository.findByOrderIdAndStatusOrderByCreatedAtAsc(
				order.getId(), DispatchOfferStatus.PENDING)).hasSize(1);
	}

	@Test
	void redispatchQueryExcludesOrdersWithActiveAssignments() {
		CustomerOrder order = saveOrder(OrderStatus.READY);
		Rider rider = saveRider("assigned-order-rider", true, true, 2);
		riderGeoService.updateLocation(rider.getId(), 16.7, 74.2);
		createActiveAssignment(order, rider);

		readyOrderRedispatchScheduler.poll();

		assertThat(dispatchOfferRepository.findByOrderIdAndStatusOrderByCreatedAtAsc(
				order.getId(), DispatchOfferStatus.PENDING)).isEmpty();
	}

	@Test
	void concurrentRedispatchWorkersCreateOnlyOnePendingOffer() throws Exception {
		CustomerOrder order = saveOrder(OrderStatus.READY);
		Rider rider = saveRider("concurrent-redispatch-rider", true, true, 2);
		riderGeoService.updateLocation(rider.getId(), 16.7, 74.2);
		CountDownLatch ready = new CountDownLatch(2);
		CountDownLatch start = new CountDownLatch(1);
		ExecutorService executor = Executors.newFixedThreadPool(2);
		try {
			Callable<DispatchService.DispatchOutcome> redispatch = () -> {
				ready.countDown();
				if (!start.await(10, TimeUnit.SECONDS)) {
					throw new IllegalStateException("Concurrent redispatch start timed out.");
				}
				return readyOrderRedispatchWorker.redispatch(order.getId());
			};
			Future<DispatchService.DispatchOutcome> first = executor.submit(redispatch);
			Future<DispatchService.DispatchOutcome> second = executor.submit(redispatch);
			assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
			start.countDown();

			assertThat(List.of(first.get(30, TimeUnit.SECONDS), second.get(30, TimeUnit.SECONDS)))
					.contains(DispatchService.DispatchOutcome.OFFER_CREATED)
					.contains(DispatchService.DispatchOutcome.PENDING_OFFER_ALREADY_EXISTS);
			assertThat(dispatchOfferRepository.findByOrderIdAndStatusOrderByCreatedAtAsc(
					order.getId(), DispatchOfferStatus.PENDING)).hasSize(1);
		} finally {
			start.countDown();
			executor.shutdownNow();
		}
	}

	@Test
	void storesAndSearchesRiderLocationInRedisContainer() {
		UUID riderId = UUID.randomUUID();
		riderGeoService.updateLocation(riderId, 16.705, 74.2433);

		var nearby = riderGeoService.findNearby(16.705, 74.2433, 1);

		assertThat(nearby).hasSize(1);
		assertThat(nearby.getFirst().riderId()).isEqualTo(riderId);
		assertThat(nearby.getFirst().distanceKm()).isBetween(0.0, 0.01);
	}

	@Test
	void nearbySearchExcludesInactiveUnavailableAndCapacityFullRiders() {
		Rider available = saveRider("available-rider", true, true, 2);
		Rider inactive = saveRider("inactive-rider", false, true, 2);
		Rider unavailable = saveRider("unavailable-rider", true, false, 2);
		Rider atCapacity = saveRider("full-rider", true, true, 1);
		createActiveAssignment(atCapacity);
		for (Rider rider : List.of(available, inactive, unavailable, atCapacity)) {
			riderGeoService.updateLocation(rider.getId(), 16.705, 74.2433);
		}

		var nearby = nearbyRiderService.findNearbyAvailableRiders(16.705, 74.2433);

		assertThat(nearby)
				.extracting(location -> location.riderId())
				.containsExactly(available.getId());
	}

	@Test
	void countsOnlyUnreleasedAssignmentsAndFindsActiveAssignmentForOrder() {
		Rider rider = saveRider("assignment-count-rider", true, true, 2);
		Assignment active = createAssignment(rider, false);
		Assignment released = createAssignment(rider, true);

		Long activeCount = new TransactionTemplate(transactionManager)
				.execute(status -> assignmentRepository
						.countByRiderIdAndReleasedAtIsNull(rider.getId()));
		assertThat(activeCount).isEqualTo(1);
		assertThat(assignmentRepository.findByOrderIdAndReleasedAtIsNull(active.getOrder().getId()))
				.isPresent()
				.get()
				.extracting(Assignment::getId)
				.isEqualTo(active.getId());
		assertThat(assignmentRepository.findByOrderIdAndReleasedAtIsNull(released.getOrder().getId()))
				.isEmpty();
	}

	@Test
	void findsPendingAndExpiredOffersAndOffersForTheirRider() {
		Rider rider = saveRider("offers-rider", true, true, 2);
		CustomerOrder order = saveOrder();
		OffsetDateTime now = OffsetDateTime.now();
		DispatchOffer pending = saveOffer(
				order, rider, DispatchOfferStatus.PENDING, now.plusSeconds(30));
		DispatchOffer expired = saveOffer(
				order, rider, DispatchOfferStatus.PENDING, now.minusSeconds(30));
		DispatchOffer accepted = saveOffer(
				order, rider, DispatchOfferStatus.ACCEPTED, now.minusSeconds(30));

		assertThat(dispatchOfferRepository.findByOrderIdAndStatusOrderByCreatedAtAsc(
				order.getId(), DispatchOfferStatus.PENDING))
				.extracting(DispatchOffer::getId)
				.containsExactlyInAnyOrder(pending.getId(), expired.getId());
		assertThat(dispatchOfferRepository.findByStatusAndExpiresAtLessThanEqualOrderByExpiresAtAsc(
				DispatchOfferStatus.PENDING, now))
				.extracting(DispatchOffer::getId)
				.contains(expired.getId())
				.doesNotContain(pending.getId(), accepted.getId());
		assertThat(dispatchOfferRepository.findByRiderIdOrderByCreatedAtDesc(rider.getId()))
				.extracting(DispatchOffer::getId)
				.containsExactlyInAnyOrder(pending.getId(), expired.getId(), accepted.getId());
	}

	@Test
	void concurrentRidersAcceptingSameOrderCreateExactlyOneAssignment() throws Exception {
		Rider firstRider = saveRider("same-order-first-rider", true, true, 2);
		Rider secondRider = saveRider("same-order-second-rider", true, true, 2);
		CustomerOrder order = saveOrder();
		DispatchOffer firstOffer = saveOffer(
				order, firstRider, DispatchOfferStatus.PENDING,
				OffsetDateTime.now().plusSeconds(30));
		DispatchOffer secondOffer = saveOffer(
				order, secondRider, DispatchOfferStatus.PENDING,
				OffsetDateTime.now().plusSeconds(30));

		List<Boolean> outcomes = runTogether(List.of(
				() -> accept(firstRider, firstOffer),
				() -> accept(secondRider, secondOffer)));

		assertThat(outcomes).containsExactlyInAnyOrder(true, false);
		assertThat(assignmentRepository.findByOrderIdAndReleasedAtIsNull(order.getId()))
				.isPresent();
		assertThat(assignmentRepository.findByOrderIdAndReleasedAtIsNull(order.getId())
				.orElseThrow().getRider().getId())
				.isIn(firstRider.getId(), secondRider.getId());
		assertThat(dispatchOfferRepository.findByOrderIdAndStatusOrderByCreatedAtAsc(
				order.getId(), DispatchOfferStatus.ACCEPTED)).hasSize(1);
	}

	@Test
	void concurrentAcceptsForDifferentOrdersCannotExceedRiderCapacity() throws Exception {
		Rider rider = saveRider("capacity-race-rider", true, true, 2);
		createActiveAssignment(rider);
		CustomerOrder firstOrder = saveOrder();
		CustomerOrder secondOrder = saveOrder();
		DispatchOffer firstOffer = saveOffer(firstOrder, rider, DispatchOfferStatus.PENDING,
				OffsetDateTime.now().plusSeconds(30));
		DispatchOffer secondOffer = saveOffer(secondOrder, rider, DispatchOfferStatus.PENDING,
				OffsetDateTime.now().plusSeconds(30));

		List<Boolean> outcomes = runTogether(List.of(
				() -> accept(rider, firstOffer),
				() -> accept(rider, secondOffer)));

		assertThat(outcomes).containsExactlyInAnyOrder(true, false);
		long assignmentCount = countActiveAssignments(rider);
		assertThat(assignmentCount).isEqualTo(2);
		assertThat(assignmentCount).isLessThanOrEqualTo(rider.getCapacity());
	}

	@Test
	void concurrentRequestsForSameOfferCreateOnlyOneAssignment() throws Exception {
		Rider rider = saveRider("same-offer-race-rider", true, true, 3);
		CustomerOrder order = saveOrder();
		DispatchOffer offer = saveOffer(order, rider, DispatchOfferStatus.PENDING,
				OffsetDateTime.now().plusSeconds(30));

		List<Boolean> outcomes = runTogether(List.of(
				() -> accept(rider, offer),
				() -> accept(rider, offer),
				() -> accept(rider, offer)));

		assertThat(outcomes).containsExactlyInAnyOrder(true, false, false);
		assertThat(assignmentRepository.findByOrderIdAndReleasedAtIsNull(order.getId()))
				.isPresent();
		assertThat(countActiveAssignments(rider))
				.isEqualTo(1);
		assertThat(dispatchOfferRepository.findById(offer.getId()).orElseThrow().getStatus())
				.isEqualTo(DispatchOfferStatus.ACCEPTED);
	}

	@Test
	void expiredOfferCannotBeAcceptedWhenRacingWithExpirationWorker() throws Exception {
		Rider rider = saveRider("expiration-race-rider", true, true, 2);
		CustomerOrder order = saveOrder();
		DispatchOffer offer = saveOffer(order, rider, DispatchOfferStatus.PENDING,
				OffsetDateTime.now().minusSeconds(1));

		List<Boolean> outcomes = runTogether(List.of(
				() -> accept(rider, offer),
				() -> {
					offerExpirationWorker.expireBatch(10);
					return false;
				}));

		assertThat(outcomes).doesNotContain(true);
		assertThat(assignmentRepository.findByOrderIdAndReleasedAtIsNull(order.getId()))
				.isEmpty();
		assertThat(dispatchOfferRepository.findById(offer.getId()).orElseThrow().getStatus())
				.isEqualTo(DispatchOfferStatus.EXPIRED);
	}

	@Test
	void concurrentExpirationWorkersExpireEachOfferOnceWithoutStateCorruption()
			throws Exception {
		Rider rider = saveRider("expiration-workers-rider", true, true, 2);
		List<DispatchOffer> offers = new java.util.ArrayList<>();
		for (int index = 0; index < 30; index++) {
			offers.add(saveOffer(saveOrder(), rider, DispatchOfferStatus.PENDING,
					OffsetDateTime.now().minusSeconds(1)));
		}

		List<Integer> processedCounts = runTogether(List.of(
				() -> offerExpirationWorker.expireBatch(1000),
				() -> offerExpirationWorker.expireBatch(1000)));

		assertThat(processedCounts).allMatch(count -> count >= 0);
		assertThat(processedCounts.stream().mapToInt(Integer::intValue).sum())
				.isGreaterThanOrEqualTo(offers.size());
		assertThat(dispatchOfferRepository.findAllById(
				offers.stream().map(DispatchOffer::getId).toList()))
				.allSatisfy(offer ->
						assertThat(offer.getStatus()).isEqualTo(DispatchOfferStatus.EXPIRED));
		for (DispatchOffer offer : offers) {
			assertThat(assignmentRepository.findByOrderIdAndReleasedAtIsNull(
					offer.getOrder().getId())).isEmpty();
		}
	}

	@Test
	void riderWriteLockWaitsForTheOwningTransaction() throws Exception {
		Rider rider = saveRider("locked-rider", true, true, 2);
		Rider unavailable = saveRider("locked-unavailable-rider", true, false, 2);
		Rider inactive = saveRider("locked-inactive-rider", false, true, 2);
		List<Boolean> ineligibleRidersFound = new TransactionTemplate(transactionManager)
				.execute(status -> List.of(
						riderRepository.findAvailableActiveByIdForUpdate(unavailable.getId())
								.isPresent(),
						riderRepository.findAvailableActiveByIdForUpdate(inactive.getId())
								.isPresent()));

		assertThat(ineligibleRidersFound).containsExactly(false, false);
		assertLockWaitsForTransaction(() -> riderRepository
				.findAvailableActiveByIdForUpdate(rider.getId())
				.orElseThrow());
	}

	@Test
	void offerWriteLockWaitsForTheOwningTransaction() throws Exception {
		Rider rider = saveRider("locked-offer-rider", true, true, 2);
		DispatchOffer offer = saveOffer(
				saveOrder(),
				rider,
				DispatchOfferStatus.PENDING,
				OffsetDateTime.now().plusSeconds(30));

		assertLockWaitsForTransaction(() -> dispatchOfferRepository
				.findByIdForUpdate(offer.getId())
				.orElseThrow());
	}

	@Test
	void claimsUnpublishedOutboxEventsInCreationOrderWithinBatchSize() {
		markExistingOutboxEventsPublished();
		List<OutboxEvent> events = saveOutboxEvents(3);
		List<UUID> expectedIds = events.stream()
				.sorted(Comparator.comparing(OutboxEvent::getCreatedAt)
						.thenComparing(OutboxEvent::getId))
				.limit(2)
				.map(OutboxEvent::getId)
				.toList();

		List<OutboxEvent> claimed = new TransactionTemplate(transactionManager)
				.execute(status -> outboxEventRepository.claimUnpublishedBatch(2));

		assertThat(claimed)
				.extracting(OutboxEvent::getId)
				.containsExactlyElementsOf(expectedIds);
		assertThat(claimed).allSatisfy(event -> assertThat(event.getPublishedAt()).isNull());
	}

	@Test
	void concurrentOutboxWorkersSkipLockedEventsAndFailedClaimsRemainRetryable()
			throws Exception {
		markExistingOutboxEventsPublished();
		OutboxEvent event = saveOutboxEvents(1).getFirst();
		TransactionTemplate transactionTemplate = new TransactionTemplate(transactionManager);
		CountDownLatch firstWorkerHasClaimed = new CountDownLatch(1);
		CountDownLatch allowFirstWorkerToFinish = new CountDownLatch(1);
		CountDownLatch secondWorkerStarted = new CountDownLatch(1);
		ExecutorService executor = Executors.newFixedThreadPool(2);
		try {
			Future<List<OutboxEvent>> firstWorker = executor.submit(() ->
					transactionTemplate.execute(status -> {
						List<OutboxEvent> claimed = outboxEventRepository.claimUnpublishedBatch(1);
						firstWorkerHasClaimed.countDown();
						awaitLatch(allowFirstWorkerToFinish);
						status.setRollbackOnly();
						return claimed;
					}));
			assertThat(firstWorkerHasClaimed.await(10, TimeUnit.SECONDS)).isTrue();

			Future<List<OutboxEvent>> secondWorker = executor.submit(() -> {
				secondWorkerStarted.countDown();
				return transactionTemplate.execute(status ->
						outboxEventRepository.claimUnpublishedBatch(1));
			});
			assertThat(secondWorkerStarted.await(10, TimeUnit.SECONDS)).isTrue();
			assertThat(secondWorker.get(10, TimeUnit.SECONDS)).isEmpty();

			allowFirstWorkerToFinish.countDown();
			assertThat(firstWorker.get(10, TimeUnit.SECONDS))
					.extracting(OutboxEvent::getId)
					.containsExactly(event.getId());

			List<OutboxEvent> retry = transactionTemplate.execute(status ->
					outboxEventRepository.claimUnpublishedBatch(1));
			assertThat(retry).extracting(OutboxEvent::getId).containsExactly(event.getId());
			assertThat(outboxEventRepository.findById(event.getId()))
					.isPresent()
					.get()
					.extracting(OutboxEvent::getPublishedAt)
					.isNull();
		} finally {
			allowFirstWorkerToFinish.countDown();
			executor.shutdownNow();
		}
	}

	private User saveUser(String prefix) {
		User user = new User();
		user.setEmail(prefix + "-" + UUID.randomUUID() + "@example.invalid");
		user.setPasswordHash("test-only-hash");
		user.setRole(UserRole.CUSTOMER);
		user.setActive(true);
		return userRepository.saveAndFlush(user);
	}

	private Restaurant saveRestaurant() {
		User account = saveUser("restaurant");
		account.setRole(UserRole.RESTAURANT);
		userRepository.saveAndFlush(account);
		Restaurant restaurant = new Restaurant();
		restaurant.setUser(account);
		restaurant.setName("Integration Restaurant");
		restaurant.setLatitude(16.7);
		restaurant.setLongitude(74.2);
		restaurant.setActive(true);
		return restaurantRepository.saveAndFlush(restaurant);
	}

	private Rider saveRider(String prefix, boolean active, boolean available, int capacity) {
		User account = new User();
		account.setEmail(prefix + "-" + UUID.randomUUID() + "@example.invalid");
		account.setPasswordHash("test-only-hash");
		account.setRole(UserRole.RIDER);
		account.setActive(active);
		account = userRepository.saveAndFlush(account);

		Rider rider = new Rider();
		rider.setUser(account);
		rider.setCapacity(capacity);
		rider.setAvailable(available);
		return riderRepository.saveAndFlush(rider);
	}

	private CustomerOrder saveOrder() {
		return saveOrder(OrderStatus.READY);
	}

	private CustomerOrder saveOrder(OrderStatus status) {
		return saveOrder(saveUser("dispatch-customer"), status);
	}

	private CustomerOrder saveOrder(User customer, OrderStatus status) {
		CustomerOrder order = new CustomerOrder();
		order.setCustomer(customer);
		order.setRestaurant(saveRestaurant());
		order.setStatus(status);
		order.setDeliveryLatitude(16.705);
		order.setDeliveryLongitude(74.2433);
		order.setTotalAmount(BigDecimal.ONE);
		return customerOrderRepository.saveAndFlush(order);
	}

	private String token(User user) {
		Instant now = Instant.now();
		JwtClaimsSet claims = JwtClaimsSet.builder()
				.issuer("tomato-live")
				.subject(user.getId().toString())
				.issuedAt(now)
				.expiresAt(now.plusSeconds(60))
				.claim("role", user.getRole().name())
				.build();
		return jwtEncoder.encode(JwtEncoderParameters.from(
				JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();
	}

	private Payment savePayment(CustomerOrder order, BigDecimal amount, PaymentStatus status) {
		Payment payment = new Payment();
		payment.setOrder(order);
		payment.setAmount(amount);
		payment.setStatus(status);
		return paymentRepository.saveAndFlush(payment);
	}

	private String paymentWebhookBody(
			String eventId, String eventType, UUID orderId, long amount) {
		return "{\"id\":\"%s\",\"type\":\"%s\",\"data\":{\"order_id\":\"%s\",\"amount\":%d}}"
				.formatted(eventId, eventType, orderId, amount);
	}

	private com.tomatolive.payment.dto.PaymentWebhookResponse processWebhook(String body) {
		byte[] rawBody = body.getBytes(StandardCharsets.UTF_8);
		return paymentWebhookService.process(paymentWebhookSignature(rawBody), rawBody);
	}

	private void assertWebhookRejected(
			String body, org.springframework.http.HttpStatus expectedStatus) {
		assertThatThrownBy(() -> processWebhook(body))
				.isInstanceOf(PaymentWebhookException.class)
				.satisfies(exception -> assertThat(((PaymentWebhookException) exception).getStatus())
						.isEqualTo(expectedStatus));
	}

	private String paymentWebhookSignature(byte[] rawBody) {
		String timestamp = Long.toString(Instant.now().getEpochSecond());
		try {
			Mac mac = Mac.getInstance("HmacSHA256");
			mac.init(new SecretKeySpec(
					TEST_PAYMENT_WEBHOOK_SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
			mac.update(timestamp.getBytes(StandardCharsets.US_ASCII));
			mac.update((byte) '.');
			mac.update(rawBody);
			return "t=" + timestamp + ",v1=" + HexFormat.of().formatHex(mac.doFinal());
		} catch (java.security.GeneralSecurityException exception) {
			throw new IllegalStateException("HMAC-SHA256 is unavailable in tests.", exception);
		}
	}

	private OutboxEvent saveReadyEvent(CustomerOrder order) {
		return saveReadyEvent(order.getId());
	}

	private OutboxEvent saveReadyEvent(UUID orderId) {
		OutboxEvent event = new OutboxEvent();
		event.setAggregateType("ORDER");
		event.setAggregateId(orderId);
		event.setEventType("ORDER_READY");
		event.setPayload(Map.of("orderId", orderId.toString()));
		return outboxEventRepository.saveAndFlush(event);
	}

	private DispatchOffer saveOffer(
			CustomerOrder order, Rider rider, DispatchOfferStatus status, OffsetDateTime expiresAt) {
		DispatchOffer offer = new DispatchOffer();
		offer.setOrder(order);
		offer.setRider(rider);
		offer.setStatus(status);
		offer.setExpiresAt(expiresAt);
		return dispatchOfferRepository.saveAndFlush(offer);
	}

	private List<OutboxEvent> saveOutboxEvents(int count) {
		List<OutboxEvent> events = new java.util.ArrayList<>();
		for (int index = 0; index < count; index++) {
			OutboxEvent event = new OutboxEvent();
			event.setAggregateType("TEST");
			event.setAggregateId(UUID.randomUUID());
			event.setEventType("OUTBOX_CLAIM_TEST");
			event.setPayload(Map.of("index", index));
			events.add(event);
		}
		return outboxEventRepository.saveAllAndFlush(events);
	}

	private void markExistingOutboxEventsPublished() {
		OffsetDateTime publishedAt = OffsetDateTime.now();
		List<OutboxEvent> unpublished = outboxEventRepository.findAll().stream()
				.filter(event -> event.getPublishedAt() == null)
				.toList();
		unpublished.forEach(event -> event.setPublishedAt(publishedAt));
		outboxEventRepository.saveAllAndFlush(unpublished);
	}

	private void awaitActiveSubscription(RedisMessageListenerContainer container) {
		long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
		while (!container.isListening() && System.nanoTime() < deadline) {
			Thread.yield();
		}
		assertThat(container.isListening()).isTrue();
	}

	private <T> void assertLockWaitsForTransaction(Supplier<T> lockOperation) throws Exception {
		TransactionTemplate transactionTemplate = new TransactionTemplate(transactionManager);
		CountDownLatch lockAcquired = new CountDownLatch(1);
		CountDownLatch releaseLock = new CountDownLatch(1);
		CountDownLatch secondWorkerStarted = new CountDownLatch(1);
		ExecutorService executor = Executors.newFixedThreadPool(2);
		try {
			Future<T> lockHolder = executor.submit(() ->
					transactionTemplate.execute(status -> {
						T locked = lockOperation.get();
						lockAcquired.countDown();
						awaitLatch(releaseLock);
						return locked;
					}));
			assertThat(lockAcquired.await(10, TimeUnit.SECONDS)).isTrue();

			Future<T> waitingWorker = executor.submit(() ->
					transactionTemplate.execute(status -> {
						secondWorkerStarted.countDown();
						return lockOperation.get();
					}));
			assertThat(secondWorkerStarted.await(10, TimeUnit.SECONDS)).isTrue();
			assertThatThrownBy(() -> waitingWorker.get(500, TimeUnit.MILLISECONDS))
					.isInstanceOf(TimeoutException.class);

			releaseLock.countDown();
			assertThat(lockHolder.get(10, TimeUnit.SECONDS)).isNotNull();
			assertThat(waitingWorker.get(10, TimeUnit.SECONDS)).isNotNull();
		} finally {
			releaseLock.countDown();
			executor.shutdownNow();
		}
	}

	private void awaitLatch(CountDownLatch latch) {
		try {
			if (!latch.await(10, TimeUnit.SECONDS)) {
				throw new IllegalStateException("Timed out waiting for concurrent test worker.");
			}
		} catch (InterruptedException exception) {
			Thread.currentThread().interrupt();
			throw new IllegalStateException("Concurrent test worker was interrupted.", exception);
		}
	}

	private boolean accept(Rider rider, DispatchOffer offer) {
		try {
			riderOfferService.acceptOffer(
					rider.getId(), offer.getId(), rider.getUser().getId());
			return true;
		} catch (com.tomatolive.dispatch.exception.DispatchOfferException conflict) {
			return false;
		}
	}

	private long countActiveAssignments(Rider rider) {
		return new TransactionTemplate(transactionManager)
				.execute(status -> assignmentRepository
						.countByRiderIdAndReleasedAtIsNull(rider.getId()));
	}

	private <T> List<T> runTogether(List<Callable<T>> actions) throws Exception {
		CountDownLatch ready = new CountDownLatch(actions.size());
		CountDownLatch start = new CountDownLatch(1);
		ExecutorService executor = Executors.newFixedThreadPool(actions.size());
		try {
			List<Future<T>> futures = actions.stream()
					.map(action -> executor.submit(() -> {
						ready.countDown();
						awaitLatch(start);
						return action.call();
					}))
					.toList();
			assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
			start.countDown();
			return futures.stream()
					.map(future -> {
						try {
							return future.get(20, TimeUnit.SECONDS);
						} catch (Exception exception) {
							throw new IllegalStateException(
									"Concurrent database operation failed.", exception);
						}
					})
					.toList();
		} finally {
			start.countDown();
			executor.shutdownNow();
		}
	}

	private void createActiveAssignment(Rider rider) {
		createAssignment(saveOrder(), rider, false);
	}

	private Assignment createAssignment(Rider rider, boolean released) {
		return createAssignment(saveOrder(), rider, released);
	}

	private Assignment createActiveAssignment(CustomerOrder order, Rider rider) {
		return createAssignment(order, rider, false);
	}

	private Assignment createAssignment(CustomerOrder order, Rider rider, boolean released) {
		Assignment assignment = new Assignment();
		assignment.setOrder(order);
		assignment.setRider(rider);
		if (released) {
			assignment.setReleasedAt(OffsetDateTime.now());
		}
		return assignmentRepository.saveAndFlush(assignment);
	}

}
