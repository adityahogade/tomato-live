package com.tomatolive.evaluation.service;

import com.tomatolive.auth.entity.User;
import com.tomatolive.auth.entity.UserRole;
import com.tomatolive.auth.repository.UserRepository;
import com.tomatolive.auth.service.JwtTokenService;
import com.tomatolive.dispatch.repository.AssignmentRepository;
import com.tomatolive.evaluation.config.EvaluationProperties;
import com.tomatolive.evaluation.dto.EvaluationActorsRequest;
import com.tomatolive.evaluation.dto.EvaluationActorsResponse;
import com.tomatolive.evaluation.exception.EvaluationActorsException;
import com.tomatolive.restaurant.entity.Restaurant;
import com.tomatolive.restaurant.repository.RestaurantRepository;
import com.tomatolive.rider.entity.Rider;
import com.tomatolive.rider.exception.RiderLocationUnavailableException;
import com.tomatolive.rider.repository.RiderRepository;
import com.tomatolive.rider.service.RiderGeoService;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class EvaluationActorsService {
	private static final int ACTOR_PROVISIONING_LOCK = 1_820_593_781;
	private static final int MAX_ACTORS_PER_ROLE = 100;

	private final EvaluationProperties evaluationProperties;
	private final EntityManager entityManager;
	private final UserRepository userRepository;
	private final RiderRepository riderRepository;
	private final RestaurantRepository restaurantRepository;
	private final AssignmentRepository assignmentRepository;
	private final PasswordEncoder passwordEncoder;
	private final JwtTokenService jwtTokenService;
	private final RiderGeoService riderGeoService;

	@Transactional
	public EvaluationActorsResponse createActors(EvaluationActorsRequest request) {
		if (!evaluationProperties.enabled()) {
			throw new EvaluationActorsException(HttpStatus.NOT_FOUND, "Evaluation endpoint is disabled.");
		}
		if (!Double.isFinite(request.near().lat()) || !Double.isFinite(request.near().lng())) {
			throw new EvaluationActorsException(HttpStatus.BAD_REQUEST, "Invalid actor location.");
		}

		entityManager.createNativeQuery("select pg_advisory_xact_lock(:lockId)")
				.setParameter("lockId", ACTOR_PROVISIONING_LOCK)
				.getSingleResult();

		List<EvaluationActorsResponse.RiderActor> riders =
				createRiders(request.riders(), request.riderCapacity(), request.near());
		List<EvaluationActorsResponse.RestaurantActor> restaurants =
				createRestaurants(request.restaurants(), request.near());
		List<EvaluationActorsResponse.CustomerActor> customers =
				createCustomers(request.customers());

		List<RiderLocationSeed> locations = riders.stream()
				.map(actor -> new RiderLocationSeed(
						actor.id(), request.near().lat(), request.near().lng()))
				.toList();
		TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
			@Override
			public void afterCommit() {
				RiderLocationUnavailableException failure = null;
				for (RiderLocationSeed location : locations) {
					try {
						riderGeoService.updateLocation(
								location.riderId(), location.latitude(), location.longitude());
					} catch (RiderLocationUnavailableException exception) {
						if (failure == null) {
							failure = exception;
						}
					}
				}
				if (failure != null) {
					throw failure;
				}
			}
		});
		return new EvaluationActorsResponse(riders, restaurants, customers);
	}

	private List<EvaluationActorsResponse.RiderActor> createRiders(
			int count, int capacity, EvaluationActorsRequest.Near near) {
		List<EvaluationActorsResponse.RiderActor> actors = new ArrayList<>(count);
		for (int index = 1; index <= count; index++) {
			User user = actorUser(UserRole.RIDER, index);
			Rider rider = riderRepository.findByUserId(user.getId()).orElseGet(() -> {
				Rider created = new Rider();
				created.setUser(user);
				return created;
			});
			if (rider.getId() != null
					&& assignmentRepository.countByRiderIdAndReleasedAtIsNull(rider.getId()) > capacity) {
				throw new EvaluationActorsException(
						HttpStatus.CONFLICT, "Requested capacity is below a rider's active assignments.");
			}
			rider.setCapacity(capacity);
			rider.setAvailable(true);
			rider = riderRepository.saveAndFlush(rider);
			actors.add(new EvaluationActorsResponse.RiderActor(
					rider.getId(), jwtTokenService.issue(user).value(), rider.getCapacity()));
		}
		return List.copyOf(actors);
	}

	private List<EvaluationActorsResponse.RestaurantActor> createRestaurants(
			int count, EvaluationActorsRequest.Near near) {
		List<EvaluationActorsResponse.RestaurantActor> actors = new ArrayList<>(count);
		for (int index = 1; index <= count; index++) {
			User user = actorUser(UserRole.RESTAURANT, index);
			Restaurant restaurant = restaurantRepository.findByUserId(user.getId()).orElseGet(() -> {
				Restaurant created = new Restaurant();
				created.setUser(user);
				return created;
			});
			restaurant.setName("Evaluation Restaurant " + index);
			restaurant.setLatitude(near.lat());
			restaurant.setLongitude(near.lng());
			restaurant.setActive(true);
			restaurant = restaurantRepository.saveAndFlush(restaurant);
			actors.add(new EvaluationActorsResponse.RestaurantActor(
					restaurant.getId(), jwtTokenService.issue(user).value()));
		}
		return List.copyOf(actors);
	}

	private List<EvaluationActorsResponse.CustomerActor> createCustomers(int count) {
		List<EvaluationActorsResponse.CustomerActor> actors = new ArrayList<>(count);
		for (int index = 1; index <= count; index++) {
			User user = actorUser(UserRole.CUSTOMER, index);
			actors.add(new EvaluationActorsResponse.CustomerActor(
					user.getId(), jwtTokenService.issue(user).value()));
		}
		return List.copyOf(actors);
	}

	private User actorUser(UserRole role, int index) {
		String email = "eval-" + role.name().toLowerCase() + "-" + index + "@tomato-live.invalid";
		User user = userRepository.findByEmail(email).orElseGet(() -> {
			User created = new User();
			created.setEmail(email);
			created.setPasswordHash(passwordEncoder.encode(UUID.randomUUID().toString()));
			created.setRole(role);
			return created;
		});
		if (user.getRole() != role) {
			throw new EvaluationActorsException(
					HttpStatus.CONFLICT, "An evaluation actor identity has an incompatible role.");
		}
		user.setActive(true);
		return userRepository.saveAndFlush(user);
	}

	private record RiderLocationSeed(UUID riderId, double latitude, double longitude) {
	}
}
