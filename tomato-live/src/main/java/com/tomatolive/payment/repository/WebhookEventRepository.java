package com.tomatolive.payment.repository;

import com.tomatolive.payment.entity.WebhookEvent;

import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;
import java.util.UUID;

public interface WebhookEventRepository extends JpaRepository<WebhookEvent, UUID> {
	Optional<WebhookEvent> findByProviderEventId(String providerEventId);

	@Modifying
	@Query(value = """
			INSERT INTO public.webhook_events (
			    provider_event_id, event_type, payload, processed_at)
			VALUES (:providerEventId, :eventType, CAST(:payload AS jsonb), NULL)
			ON CONFLICT (provider_event_id) DO NOTHING
			""", nativeQuery = true)
	@Transactional(propagation = Propagation.MANDATORY)
	int insertIfAbsent(
			@Param("providerEventId") String providerEventId,
			@Param("eventType") String eventType,
			@Param("payload") String payload);

	@Modifying
	@Query(value = """
			UPDATE public.webhook_events
			SET order_id = :orderId, processed_at = :processedAt
			WHERE provider_event_id = :providerEventId
			  AND processed_at IS NULL
			""", nativeQuery = true)
	@Transactional(propagation = Propagation.MANDATORY)
	int markProcessed(
			@Param("providerEventId") String providerEventId,
			@Param("orderId") UUID orderId,
			@Param("processedAt") java.time.OffsetDateTime processedAt);
}
