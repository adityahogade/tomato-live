package com.tomatolive.dispatch.entity;

import com.tomatolive.order.entity.CustomerOrder;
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
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;

import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(name = "dispatch_offers", schema = "public")
@Getter
@Setter
@NoArgsConstructor
public class DispatchOffer {
	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	@Column(name = "id", nullable = false, updatable = false)
	private UUID id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "order_id", nullable = false)
	private CustomerOrder order;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "rider_id", nullable = false)
	private Rider rider;

	@Enumerated(EnumType.STRING)
	@Column(name = "status", nullable = false)
	private DispatchOfferStatus status = DispatchOfferStatus.PENDING;

	@Column(name = "expires_at", nullable = false)
	private OffsetDateTime expiresAt;

	@CreationTimestamp
	@Column(name = "created_at", nullable = false, updatable = false)
	private OffsetDateTime createdAt;

	@Column(name = "responded_at")
	private OffsetDateTime respondedAt;
}
