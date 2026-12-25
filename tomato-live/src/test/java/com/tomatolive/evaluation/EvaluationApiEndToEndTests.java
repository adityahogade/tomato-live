package com.tomatolive.evaluation;

import com.tomatolive.auth.entity.UserRole;
import com.tomatolive.auth.repository.UserRepository;
import com.tomatolive.dispatch.entity.Assignment;
import com.tomatolive.dispatch.entity.DispatchOfferStatus;
import com.tomatolive.dispatch.repository.AssignmentRepository;
import com.tomatolive.dispatch.repository.DispatchOfferRepository;
import com.tomatolive.order.entity.CustomerOrder;
import com.tomatolive.order.entity.OrderStatus;
import com.tomatolive.order.repository.CustomerOrderRepository;
import com.tomatolive.payment.entity.Payment;
import com.tomatolive.payment.entity.PaymentStatus;
import com.tomatolive.payment.repository.PaymentRepository;
import com.tomatolive.restaurant.entity.Restaurant;
import com.tomatolive.restaurant.repository.RestaurantRepository;
import com.tomatolive.rider.entity.Rider;
import com.tomatolive.rider.repository.RiderRepository;
import com.tomatolive.rider.service.RiderGeoService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class EvaluationApiEndToEndTests {
	private static final String JWT_SECRET = "evaluation-e2e-test-secret-at-least-32-bytes";
	private static final String WEBHOOK_SECRET = UUID.randomUUID().toString();
	private static final HttpClient HTTP_CLIENT = HttpClient.newBuilder()
			.connectTimeout(Duration.ofSeconds(10))
			.build();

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

	@DynamicPropertySource
	static void configureApplication(DynamicPropertyRegistry registry) {
		registry.add("spring.datasource.url", postgres::getJdbcUrl);
		registry.add("spring.datasource.username", postgres::getUsername);
		registry.add("spring.datasource.password", postgres::getPassword);
		registry.add("app.security.jwt.secret", () -> JWT_SECRET);
		registry.add("PAYMENT_WEBHOOK_SECRET", () -> WEBHOOK_SECRET);
		registry.add("REDIS_HOST", redis::getHost);
		registry.add("REDIS_PORT", () -> redis.getMappedPort(6379));
		registry.add("REDIS_USERNAME", () -> "");
		registry.add("REDIS_PASSWORD", () -> "");
		registry.add("spring.data.redis.ssl.enabled", () -> false);
		registry.add("app.evaluation.enabled", () -> true);
		registry.add("app.support.ai.api-key", () -> "");
		registry.add("app.dispatch.outbox-poll-interval", () -> "100ms");
		registry.add("app.dispatch.offer-expiration-interval", () -> "PT24H");
		registry.add("app.dispatch.redispatch-interval", () -> "PT24H");
	}

	@LocalServerPort
	private int port;

	@Autowired private JsonMapper jsonMapper;
	@Autowired private UserRepository userRepository;
	@Autowired private CustomerOrderRepository orderRepository;
	@Autowired private RestaurantRepository restaurantRepository;
	@Autowired private RiderRepository riderRepository;
	@Autowired private DispatchOfferRepository offerRepository;
	@Autowired private AssignmentRepository assignmentRepository;
	@Autowired private PaymentRepository paymentRepository;
	@Autowired private RiderGeoService riderGeoService;
	@Autowired private PlatformTransactionManager transactionManager;

	@Test
	void completesChallengeFlowThroughPublicApisAndRealPostgresRedis() throws Exception {
		HttpResponse<String> docs = request("GET", "/docs", null, null, Map.of());
		assertThat(docs.statusCode()).isEqualTo(200);
		assertThat(docs.headers().firstValue("Content-Type").orElse(""))
				.contains("application/yaml");
		assertThat(docs.body()).contains("/api/eval/actors", "/api/support/ask");
		assertThat(request("GET", "/actuator/health/readiness", null, null, Map.of())
				.statusCode()).isEqualTo(200);

		assertThat(request("POST", "/api/eval/actors",
				"{\"riders\":0,\"restaurants\":2,\"customers\":5,"
						+ "\"near\":{\"lat\":18.5204,\"lng\":73.8567},\"rider_capacity\":2}",
				null, Map.of()).statusCode()).isEqualTo(400);
		assertThat(request("POST", "/api/eval/actors",
				"{\"riders\":10,\"restaurants\":2,\"customers\":5,"
						+ "\"near\":{\"lat\":95,\"lng\":73.8567},\"rider_capacity\":2}",
				null, Map.of()).statusCode()).isEqualTo(400);

		String actorsRequest = """
				{"riders":10,"restaurants":2,"customers":5,
				 "near":{"lat":18.5204,"lng":73.8567},"rider_capacity":2}
				""";
		long usersBeforeActors = userRepository.count();
		HttpResponse<String> actorsResponse =
				request("POST", "/api/eval/actors", actorsRequest, null, Map.of());
		assertThat(actorsResponse.statusCode()).isEqualTo(200);
		JsonNode actors = jsonMapper.readTree(actorsResponse.body());
		assertThat(actors.path("riders").size()).isEqualTo(10);
		assertThat(actors.path("restaurants").size()).isEqualTo(2);
		assertThat(actors.path("customers").size()).isEqualTo(5);

		Map<UUID, String> riderTokens = new HashMap<>();
		for (JsonNode actor : actors.path("riders")) {
			UUID riderId = UUID.fromString(actor.path("id").asString());
			assertThat(actor.path("capacity").asInt()).isEqualTo(2);
			riderTokens.put(riderId, actor.path("token").asString());
			Rider rider = riderRepository.findById(riderId).orElseThrow();
			assertThat(rider.getCapacity()).isEqualTo(2);
			assertThat(rider.getAvailable()).isTrue();
			var location = riderGeoService.findCurrentLocation(riderId).orElseThrow();
			assertThat(location.latitude()).isBetween(18.5203, 18.5205);
		}
		UUID restaurantId = UUID.fromString(actors.path("restaurants").get(0).path("id").asString());
		String restaurantToken = actors.path("restaurants").get(0).path("token").asString();
		String customerToken = actors.path("customers").get(0).path("token").asString();
		UUID customerId = UUID.fromString(actors.path("customers").get(0).path("id").asString());
		Restaurant restaurant = restaurantRepository.findById(restaurantId).orElseThrow();
		assertThat(restaurant.getLatitude()).isEqualTo(18.5204);
		assertThat(userRepository.findById(customerId).orElseThrow().getRole())
				.isEqualTo(UserRole.CUSTOMER);

		HttpResponse<String> repeatedActors =
				request("POST", "/api/eval/actors", actorsRequest, null, Map.of());
		assertThat(repeatedActors.statusCode()).isEqualTo(200);
		assertThat(jsonMapper.readTree(repeatedActors.body())
				.path("riders").get(0).path("id").asString())
				.isEqualTo(actors.path("riders").get(0).path("id").asString());
		assertThat(userRepository.count()).isEqualTo(usersBeforeActors + 17);

		String idempotencyKey = "evaluation-" + UUID.randomUUID();
		String orderRequest = """
				{"restaurantId":"%s","deliveryLatitude":18.521,
				 "deliveryLongitude":73.857,
				 "items":[{"itemName":"Evaluation Meal","quantity":1,"unitPrice":50000}]}
				""".formatted(restaurantId);
		long orderCountBefore = orderRepository.count();
		HttpResponse<String> createdOrder = request(
				"POST", "/api/orders", orderRequest, customerToken,
				Map.of("Idempotency-Key", idempotencyKey));
		assertThat(createdOrder.statusCode()).isEqualTo(201);
		UUID orderId = UUID.fromString(jsonMapper.readTree(createdOrder.body()).path("id").asString());
		HttpResponse<String> replayedOrder = request(
				"POST", "/api/orders", orderRequest, customerToken,
				Map.of("Idempotency-Key", idempotencyKey));
		assertThat(replayedOrder.statusCode()).isEqualTo(201);
		assertThat(jsonMapper.readTree(replayedOrder.body()).path("id").asString())
				.isEqualTo(orderId.toString());
		assertThat(orderRepository.count()).isEqualTo(orderCountBefore + 1);

		assertThat(request("POST", "/api/orders/" + orderId + "/status",
				"{\"status\":\"ACCEPTED\"}", restaurantToken, Map.of()).statusCode()).isEqualTo(200);
		assertThat(request("POST", "/api/orders/" + orderId + "/status",
				"{\"status\":\"READY\"}", restaurantToken, Map.of()).statusCode()).isEqualTo(200);

		EvaluationOffer offer = awaitOffer(orderId);
		UUID assignedRiderId = offer.riderId();
		String riderToken = riderTokens.get(assignedRiderId);
		assertThat(riderToken).isNotBlank();
		HttpResponse<String> offersResponse = request(
				"GET", "/api/riders/" + assignedRiderId + "/offers", null, riderToken, Map.of());
		assertThat(offersResponse.statusCode()).isEqualTo(200);
		JsonNode offers = jsonMapper.readTree(offersResponse.body()).path("offers");
		assertThat(offers.size()).isEqualTo(1);
		UUID offerId = UUID.fromString(offers.get(0).path("offer_id").asString());
		assertThat(offerId).isEqualTo(offer.offerId());

		HttpResponse<String> acceptedOffer = request(
				"POST",
				"/api/riders/" + assignedRiderId + "/offers/" + offerId + "/accept",
				null, riderToken, Map.of());
		assertThat(acceptedOffer.statusCode()).isEqualTo(200);
		assertThat(assignmentRepository.findByOrderIdAndReleasedAtIsNull(orderId))
				.isPresent()
				.get()
				.extracting(Assignment::getRider)
				.extracting(Rider::getId)
				.isEqualTo(assignedRiderId);
		assertThat(assignmentRepository.count()).isEqualTo(1);

		String firstLocation = "{\"latitude\":18.521,\"longitude\":73.857}";
		assertThat(request("POST", "/api/riders/" + assignedRiderId + "/location",
				firstLocation, riderToken, Map.of()).statusCode()).isEqualTo(200);
		HttpResponse<String> orderDetails = request(
				"GET", "/api/orders/" + orderId, null, customerToken, Map.of());
		assertThat(orderDetails.statusCode()).isEqualTo(200);
		assertThat(jsonMapper.readTree(orderDetails.body()).path("status").asString())
				.isEqualTo("READY");

		streamTrackingAndVerifyLocationEvent(orderId, customerToken, assignedRiderId, riderToken);

		CustomerOrder order = orderRepository.findById(orderId).orElseThrow();
		Payment payment = new Payment();
		payment.setOrder(order);
		payment.setAmount(order.getTotalAmount());
		payment.setStatus(PaymentStatus.PENDING);
		paymentRepository.saveAndFlush(payment);
		String webhookBody = """
				{"id":"evt-eval-%s","type":"payment.succeeded",
				 "data":{"order_id":"%s","amount":50000}}
				""".formatted(UUID.randomUUID(), orderId);
		String webhookSignature = signWebhook(webhookBody);
		HttpResponse<String> webhook = request(
				"POST", "/api/payments/webhook", webhookBody, null,
				Map.of("X-Signature", webhookSignature));
		assertThat(webhook.statusCode()).isEqualTo(200);
		assertThat(jsonMapper.readTree(webhook.body()).path("status").asString())
				.isEqualTo("processed");
		HttpResponse<String> duplicateWebhook = request(
				"POST", "/api/payments/webhook", webhookBody, null,
				Map.of("X-Signature", signWebhook(webhookBody)));
		assertThat(duplicateWebhook.statusCode()).isEqualTo(200);
		assertThat(jsonMapper.readTree(duplicateWebhook.body()).path("status").asString())
				.isEqualTo("duplicate");
		assertThat(paymentRepository.findByOrderId(orderId).orElseThrow().getStatus())
				.isEqualTo(PaymentStatus.SUCCEEDED);

		HttpResponse<String> support = request(
				"POST", "/api/support/ask",
				"{\"orderId\":\"%s\",\"question\":\"Has my payment completed?\"}"
						.formatted(orderId),
				customerToken, Map.of());
		assertThat(support.statusCode()).isEqualTo(200);
		assertThat(jsonMapper.readTree(support.body()).path("answer").asString())
				.contains("SUCCEEDED", "50000");
	}

	private EvaluationOffer awaitOffer(UUID orderId) throws InterruptedException {
		long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(15);
		while (System.nanoTime() < deadline) {
			var offers = new TransactionTemplate(transactionManager).execute(status ->
					offerRepository.findByOrderIdAndStatusOrderByCreatedAtAsc(
									orderId, DispatchOfferStatus.PENDING).stream()
							.map(offer -> new EvaluationOffer(
									offer.getId(), offer.getRider().getId()))
							.toList());
			if (!offers.isEmpty()) {
				return offers.getFirst();
			}
			Thread.sleep(50);
		}
		throw new AssertionError("The outbox worker did not create a dispatch offer within 15 seconds.");
	}

	private void streamTrackingAndVerifyLocationEvent(
			UUID orderId, String customerToken, UUID riderId, String riderToken) throws Exception {
		HttpRequest request = HttpRequest.newBuilder(uri("/api/orders/" + orderId + "/track"))
				.header("Authorization", "Bearer " + customerToken)
				.header("Accept", "text/event-stream")
				.timeout(Duration.ofSeconds(30))
				.GET()
				.build();
		HttpResponse<Stream<String>> response = HTTP_CLIENT.send(
				request, HttpResponse.BodyHandlers.ofLines());
		assertThat(response.statusCode()).isEqualTo(200);
		assertThat(response.headers().firstValue("Content-Type").orElse(""))
				.contains("text/event-stream");

		CountDownLatch initialStatus = new CountDownLatch(1);
		CountDownLatch locationEvent = new CountDownLatch(1);
		AtomicReference<String> eventName = new AtomicReference<>();
		AtomicReference<String> statusPayload = new AtomicReference<>();
		AtomicReference<String> locationPayload = new AtomicReference<>();
		List<String> receivedLines = new CopyOnWriteArrayList<>();
		ExecutorService reader = Executors.newSingleThreadExecutor();
		try {
			reader.submit(() -> response.body().forEach(line -> {
				receivedLines.add(line);
				if (line.startsWith("event:")) {
					eventName.set(line.substring("event:".length()).trim());
				} else if (line.startsWith("data: ")) {
					String event = eventName.getAndSet(null);
					String payload = line.substring("data: ".length());
					if ("ORDER_STATUS".equals(event) && payload.contains("\"status\":\"READY\"")) {
						statusPayload.set(payload);
						initialStatus.countDown();
					                                        } else if ("RIDER_LOCATION".equals(event)
                                                && payload.contains("\"latitude\":18.522")
                                                && payload.contains("\"longitude\":73.858")) {
                                                locationPayload.set(payload);
                                                locationEvent.countDown();
                                        }
				}
			}));
			assertThat(initialStatus.await(5, TimeUnit.SECONDS))
					.withFailMessage("No initial order-status SSE event received; lines: %s", receivedLines)
					.isTrue();
			assertThat(statusPayload.get()).contains("\"status\":\"READY\"");
			HttpResponse<String> update = request(
					"POST", "/api/riders/" + riderId + "/location",
					"{\"latitude\":18.522,\"longitude\":73.858}",
					riderToken, Map.of());
			assertThat(update.statusCode()).isEqualTo(200);
			assertThat(locationEvent.await(5, TimeUnit.SECONDS))
					.withFailMessage("No rider-location SSE event received; lines: %s", receivedLines)
					.isTrue();
			assertThat(locationPayload.get())
					.contains("\"latitude\":18.522", "\"longitude\":73.858");
		} finally {
			response.body().close();
			reader.shutdownNow();
			reader.awaitTermination(2, TimeUnit.SECONDS);
		}
	}

	private HttpResponse<String> request(
			String method,
			String path,
			String body,
			String bearerToken,
			Map<String, String> headers) throws Exception {
		HttpRequest.Builder builder = HttpRequest.newBuilder(uri(path))
				.timeout(Duration.ofSeconds(20))
				.header("Accept", "/docs".equals(path) ? "application/yaml" : "application/json");
		if (body != null) {
			builder.header("Content-Type", "application/json");
		}
		if (bearerToken != null) {
			builder.header("Authorization", "Bearer " + bearerToken);
		}
		headers.forEach(builder::header);
		if ("GET".equals(method)) {
			builder.GET();
		} else {
			builder.method(method, body == null
					? HttpRequest.BodyPublishers.noBody()
					: HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8));
		}
		return HTTP_CLIENT.send(builder.build(), HttpResponse.BodyHandlers.ofString());
	}

	private URI uri(String path) {
		return URI.create("http://localhost:" + port + path);
	}

	private String signWebhook(String body) throws Exception {
		String timestamp = Long.toString(Instant.now().getEpochSecond());
		Mac mac = Mac.getInstance("HmacSHA256");
		mac.init(new SecretKeySpec(
				WEBHOOK_SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
		mac.update(timestamp.getBytes(StandardCharsets.US_ASCII));
		mac.update((byte) '.');
		mac.update(body.getBytes(StandardCharsets.UTF_8));
		return "t=" + timestamp + ",v1="
				+ java.util.HexFormat.of().formatHex(mac.doFinal());
	}

	private record EvaluationOffer(UUID offerId, UUID riderId) {
	}
}
