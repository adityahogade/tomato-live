package com.tomatolive.dispatch.repository;

import com.tomatolive.dispatch.entity.DispatchOffer;
import com.tomatolive.dispatch.entity.DispatchOfferStatus;

import jakarta.persistence.LockModeType;
import jakarta.persistence.QueryHint;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.QueryHints;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface DispatchOfferRepository extends JpaRepository<DispatchOffer, UUID> {
	List<DispatchOffer> findByRiderIdAndStatus(UUID riderId, DispatchOfferStatus status);

	List<DispatchOffer> findByRiderIdOrderByCreatedAtDesc(UUID riderId);

	List<DispatchOffer> findByOrderIdAndStatusOrderByCreatedAtAsc(
			UUID orderId, DispatchOfferStatus status);

	boolean existsByOrderIdAndStatusAndExpiresAtAfter(
			UUID orderId, DispatchOfferStatus status, OffsetDateTime expiresAt);

	List<DispatchOffer> findByStatusAndExpiresAtLessThanEqualOrderByExpiresAtAsc(
			DispatchOfferStatus status, OffsetDateTime expiresAt);

	List<DispatchOffer> findByRiderIdAndStatusAndExpiresAtAfterOrderByCreatedAtDesc(
			UUID riderId, DispatchOfferStatus status, OffsetDateTime expiresAt);

	@Query("select offer.order.id from DispatchOffer offer where offer.id = :id")
	Optional<UUID> findOrderIdById(@Param("id") UUID id);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@QueryHints(@QueryHint(name = "jakarta.persistence.lock.timeout", value = "-2"))
	@Query("""
			select offer
			from DispatchOffer offer
			where offer.status = :pendingStatus
			  and offer.expiresAt <= :now
			order by offer.expiresAt asc
			""")
	List<DispatchOffer> findExpiredPendingForUpdate(
			@Param("pendingStatus") DispatchOfferStatus pendingStatus,
			@Param("now") OffsetDateTime now,
			Pageable pageable);

	@Transactional(propagation = Propagation.MANDATORY)
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select offer from DispatchOffer offer where offer.id = :id")
	Optional<DispatchOffer> findByIdForUpdate(@Param("id") UUID id);
}
