package com.tomatolive.restaurant.repository;

import com.tomatolive.restaurant.entity.Restaurant;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface RestaurantRepository extends JpaRepository<Restaurant, UUID> {
	Optional<Restaurant> findByUserId(UUID userId);
}
