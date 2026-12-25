package com.tomatolive.common.repository;

import com.tomatolive.common.entity.OutboxEvent;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Collection;
import java.util.UUID;

public interface OutboxEventRepository extends JpaRepository<OutboxEvent, UUID> {
	List<OutboxEvent> findByPublishedAtIsNullOrderByCreatedAtAsc(Pageable pageable);

	/**
	 * Locks an unpublished batch until the caller's transaction completes.
	 * Process and publish the events in that transaction so failures leave them retryable.
	 */
	@Transactional(propagation = Propagation.MANDATORY)
	@Query(value = """
			select *
			from public.outbox_events
			where published_at is null
			order by created_at asc, id asc
			limit :batchSize
			for update skip locked
			""", nativeQuery = true)
	List<OutboxEvent> claimUnpublishedBatch(@Param("batchSize") int batchSize);

	@Transactional(propagation = Propagation.MANDATORY)
	@Query(value = """
			select *
			from public.outbox_events
			where published_at is null
			  and id not in (:excludedIds)
			order by created_at asc, id asc
			limit :batchSize
			for update skip locked
			""", nativeQuery = true)
	List<OutboxEvent> claimUnpublishedBatchExcluding(
			@Param("batchSize") int batchSize,
			@Param("excludedIds") Collection<UUID> excludedIds);

	@Modifying
	@Transactional(propagation = Propagation.MANDATORY)
	@Query("""
			update OutboxEvent event
			set event.attempts = event.attempts + 1
			where event.id = :eventId and event.publishedAt is null
			""")
	int incrementAttemptsIfUnpublished(@Param("eventId") UUID eventId);
}
