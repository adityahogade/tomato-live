package com.tomatolive.common.repository;

import com.tomatolive.common.entity.IdempotencyRecord;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface IdempotencyRecordRepository extends JpaRepository<IdempotencyRecord, UUID> {
	Optional<IdempotencyRecord> findByIdempotencyKey(String idempotencyKey);

	@Modifying
	@Query(value = """
			INSERT INTO public.idempotency_records (idempotency_key, user_id, request_hash)
			VALUES (:key, :userId, :requestHash)
			ON CONFLICT (idempotency_key) DO NOTHING
			""", nativeQuery = true)
	int reserveKey(
			@Param("key") String key,
			@Param("userId") UUID userId,
			@Param("requestHash") String requestHash);
}
