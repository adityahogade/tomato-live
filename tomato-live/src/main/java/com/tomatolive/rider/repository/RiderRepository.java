package com.tomatolive.rider.repository;

import com.tomatolive.rider.entity.Rider;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface RiderRepository extends JpaRepository<Rider, UUID> {
	Optional<Rider> findByUserId(UUID userId);

	@Query("select rider.id from Rider rider where rider.user.id = :userId")
	Optional<UUID> findRiderIdByUserId(@Param("userId") UUID userId);

	@Transactional(propagation = Propagation.MANDATORY)
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select rider from Rider rider where rider.id = :riderId")
	Optional<Rider> findByIdForUpdate(@Param("riderId") UUID riderId);

	@Transactional(propagation = Propagation.MANDATORY)
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("""
			select rider
			from Rider rider
			join rider.user account
			where rider.id = :riderId
			  and rider.available = true
			  and account.active = true
			""")
	Optional<Rider> findAvailableActiveByIdForUpdate(@Param("riderId") UUID riderId);

	@Query("""
			select rider.id
			from Rider rider
			join rider.user account
			where rider.id in :riderIds
			  and rider.available = true
			  and account.active = true
			  and rider.capacity > (
			      select count(activeAssignment.id)
			      from Assignment activeAssignment
			      where activeAssignment.rider = rider
			        and activeAssignment.releasedAt is null
			  )
			""")
	List<UUID> findAvailableRiderIds(@Param("riderIds") Collection<UUID> riderIds);
}
