package com.tomatolive.dispatch.repository;

import com.tomatolive.dispatch.entity.Assignment;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;
import java.util.UUID;

public interface AssignmentRepository extends JpaRepository<Assignment, UUID> {
	Optional<Assignment> findByOrderIdAndReleasedAtIsNull(UUID orderId);

	@Transactional(propagation = Propagation.MANDATORY)
	long countByRiderIdAndReleasedAtIsNull(UUID riderId);
}
