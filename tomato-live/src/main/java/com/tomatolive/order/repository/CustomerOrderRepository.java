package com.tomatolive.order.repository;

import com.tomatolive.dispatch.entity.DispatchOfferStatus;
import com.tomatolive.order.entity.CustomerOrder;
import com.tomatolive.order.entity.OrderStatus;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CustomerOrderRepository extends JpaRepository<CustomerOrder, UUID> {
	List<CustomerOrder> findByCustomerIdOrderByCreatedAtDesc(UUID customerId);

	List<CustomerOrder> findByRestaurantIdAndStatusOrderByCreatedAtAsc(
			UUID restaurantId, OrderStatus status);

	@Query("""
			select customerOrder.id
			from CustomerOrder customerOrder
			where customerOrder.status = :readyStatus
			  and customerOrder.assignedRider is null
			  and not exists (
			      select assignment.id
			      from Assignment assignment
			      where assignment.order = customerOrder
			        and assignment.releasedAt is null
			  )
			  and not exists (
			      select offer.id
			      from DispatchOffer offer
			      where offer.order = customerOrder
			        and offer.status = :pendingOfferStatus
			        and offer.expiresAt > :now
			  )
			order by customerOrder.createdAt asc, customerOrder.id asc
			""")
	List<UUID> findReadyOrderIdsForRedispatch(
			@Param("readyStatus") OrderStatus readyStatus,
			@Param("pendingOfferStatus") DispatchOfferStatus pendingOfferStatus,
			@Param("now") OffsetDateTime now,
			Pageable pageable);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select o from CustomerOrder o where o.id = :id")
	Optional<CustomerOrder> findByIdForUpdate(@Param("id") UUID id);
}
