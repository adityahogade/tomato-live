package com.tomatolive;

import com.tomatolive.auth.entity.User;
import com.tomatolive.auth.entity.UserRole;
import com.tomatolive.common.entity.IdempotencyRecord;
import com.tomatolive.common.entity.OutboxEvent;
import com.tomatolive.dispatch.entity.Assignment;
import com.tomatolive.dispatch.entity.DispatchOffer;
import com.tomatolive.dispatch.entity.DispatchOfferStatus;
import com.tomatolive.order.entity.CustomerOrder;
import com.tomatolive.order.entity.OrderEvent;
import com.tomatolive.order.entity.OrderItem;
import com.tomatolive.order.entity.OrderStatus;
import com.tomatolive.payment.entity.Payment;
import com.tomatolive.payment.entity.PaymentStatus;
import com.tomatolive.payment.entity.WebhookEvent;
import com.tomatolive.restaurant.entity.Restaurant;
import com.tomatolive.rider.entity.Rider;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class EntityMappingTests {
	private static final Map<Class<?>, String> TABLES = Map.ofEntries(
			Map.entry(User.class, "users"),
			Map.entry(Restaurant.class, "restaurants"),
			Map.entry(Rider.class, "riders"),
			Map.entry(CustomerOrder.class, "orders"),
			Map.entry(OrderItem.class, "order_items"),
			Map.entry(Payment.class, "payments"),
			Map.entry(DispatchOffer.class, "dispatch_offers"),
			Map.entry(Assignment.class, "assignments"),
			Map.entry(OrderEvent.class, "order_events"),
			Map.entry(IdempotencyRecord.class, "idempotency_records"),
			Map.entry(WebhookEvent.class, "webhook_events"),
			Map.entry(OutboxEvent.class, "outbox_events"));

	@Test
	void mapsAllTwelveEntitiesAndUuidIdentifiers() throws NoSuchFieldException {
		assertThat(TABLES).hasSize(12);
		for (Map.Entry<Class<?>, String> mapping : TABLES.entrySet()) {
			Class<?> entityType = mapping.getKey();
			assertThat(entityType.isAnnotationPresent(Entity.class)).isTrue();
			assertThat(entityType.getAnnotation(Table.class).name()).isEqualTo(mapping.getValue());
			assertThat(entityType.getAnnotation(Table.class).schema()).isEqualTo("public");
			Field id = field(entityType, "id");
			assertThat(id.getType()).isEqualTo(UUID.class);
			assertThat(id.isAnnotationPresent(Id.class)).isTrue();
			assertThat(id.getAnnotation(GeneratedValue.class).strategy())
					.isEqualTo(GenerationType.UUID);
		}
	}

	@Test
	void usesSchemaCompatibleScalarAndJsonTypes() throws NoSuchFieldException {
		assertFieldType(User.class, "active", Boolean.class);
		assertFieldType(Restaurant.class, "latitude", Double.class);
		assertFieldType(Restaurant.class, "longitude", Double.class);
		assertFieldType(Rider.class, "capacity", Integer.class);
		assertFieldType(CustomerOrder.class, "totalAmount", BigDecimal.class);
		assertFieldType(OrderItem.class, "quantity", Integer.class);
		assertFieldType(OrderItem.class, "unitPrice", BigDecimal.class);
		assertFieldType(Payment.class, "amount", BigDecimal.class);
		assertFieldType(OutboxEvent.class, "attempts", Integer.class);
		assertFieldType(User.class, "createdAt", OffsetDateTime.class);

		assertJsonbField(OrderEvent.class, "eventData");
		assertJsonbField(IdempotencyRecord.class, "responseBody");
		assertJsonbField(WebhookEvent.class, "payload");
		assertJsonbField(OutboxEvent.class, "payload");
	}

	@Test
	void storesCheckedEnumsAsStrings() throws NoSuchFieldException {
		assertStringEnum(User.class, "role", UserRole.class);
		assertStringEnum(CustomerOrder.class, "status", OrderStatus.class);
		assertStringEnum(Payment.class, "status", PaymentStatus.class);
		assertStringEnum(DispatchOffer.class, "status", DispatchOfferStatus.class);
	}

	@Test
	void mapsNullableFieldsAndLazyRelationshipsWithoutCascades() throws NoSuchFieldException {
		assertThat(field(Rider.class, "lastSeenAt").getAnnotation(Column.class).nullable()).isTrue();
		assertThat(field(Payment.class, "providerPaymentId")
				.getAnnotation(Column.class).nullable()).isTrue();
		assertThat(field(IdempotencyRecord.class, "responseStatus")
				.getAnnotation(Column.class).nullable()).isTrue();
		assertThat(field(WebhookEvent.class, "order")
				.getAnnotation(JoinColumn.class).nullable()).isTrue();

		assertLazyManyToOne(CustomerOrder.class, "customer", "customer_id");
		assertLazyManyToOne(OrderItem.class, "order", "order_id");
		assertLazyManyToOne(DispatchOffer.class, "rider", "rider_id");
		assertLazyOneToOne(Restaurant.class, "user", "user_id");
		assertLazyOneToOne(Assignment.class, "order", "order_id");
	}

	private static void assertFieldType(Class<?> entityType, String fieldName, Class<?> expectedType)
			throws NoSuchFieldException {
		assertThat(field(entityType, fieldName).getType()).isEqualTo(expectedType);
	}

	private static void assertJsonbField(Class<?> entityType, String fieldName)
			throws NoSuchFieldException {
		Field field = field(entityType, fieldName);
		assertThat(field.getType()).isEqualTo(Map.class);
		assertThat(field.getAnnotation(JdbcTypeCode.class).value()).isEqualTo(SqlTypes.JSON);
		assertThat(field.getAnnotation(Column.class).columnDefinition()).isEqualTo("jsonb");
	}

	private static void assertStringEnum(Class<?> entityType, String fieldName, Class<?> enumType)
			throws NoSuchFieldException {
		Field field = field(entityType, fieldName);
		assertThat(field.getType()).isEqualTo(enumType);
		assertThat(field.getAnnotation(Enumerated.class).value()).isEqualTo(EnumType.STRING);
	}

	private static void assertLazyManyToOne(Class<?> entityType, String fieldName, String columnName)
			throws NoSuchFieldException {
		Field field = field(entityType, fieldName);
		assertThat(field.getAnnotation(ManyToOne.class).fetch()).isEqualTo(FetchType.LAZY);
		assertThat(field.getAnnotation(ManyToOne.class).cascade()).isEmpty();
		assertThat(field.getAnnotation(JoinColumn.class).name()).isEqualTo(columnName);
	}

	private static void assertLazyOneToOne(Class<?> entityType, String fieldName, String columnName)
			throws NoSuchFieldException {
		Field field = field(entityType, fieldName);
		assertThat(field.getAnnotation(OneToOne.class).fetch()).isEqualTo(FetchType.LAZY);
		assertThat(field.getAnnotation(OneToOne.class).cascade()).isEmpty();
		assertThat(field.getAnnotation(JoinColumn.class).name()).isEqualTo(columnName);
	}

	private static Field field(Class<?> entityType, String fieldName) throws NoSuchFieldException {
		return entityType.getDeclaredField(fieldName);
	}
}
