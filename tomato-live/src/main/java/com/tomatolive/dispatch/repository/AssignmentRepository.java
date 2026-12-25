package com.tomatolive.dispatch.repository;

import com.tomatolive.dispatch.entity.Assignment;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AssignmentRepository extends JpaRepository<Assignment, UUID> {
	Optional<Assignment> findByOrderIdAndReleasedAtIsNull(UUID orderId);

	@Transactional(propagation = Propagation.MANDATORY)
	long countByRiderIdAndReleasedAtIsNull(UUID riderId);

	@Query("""
			select assignment.order.id
			from Assignment assignment
			where assignment.rider.id = :riderId
			  and assignment.releasedAt is null
			""")
	List<UUID> findActiveOrderIdsByRiderId(@Param("riderId") UUID riderId);
}
