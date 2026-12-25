package com.tomatolive.rider.service;

import com.tomatolive.rider.exception.RiderLocationUnavailableException;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataAccessException;
import org.springframework.data.geo.Circle;
import org.springframework.data.geo.Distance;
import org.springframework.data.geo.GeoResults;
import org.springframework.data.geo.Metrics;
import org.springframework.data.geo.Point;
import org.springframework.data.redis.connection.RedisGeoCommands;
import org.springframework.data.redis.connection.RedisGeoCommands.GeoLocation;
import org.springframework.data.redis.core.GeoOperations;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.DateTimeException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class RiderGeoService {
	public static final String LOCATIONS_KEY = "tomato:riders:locations";
	private static final String HEARTBEAT_KEY_PREFIX = "tomato:riders:heartbeat:";
	private static final Duration HEARTBEAT_TTL = Duration.ofSeconds(120);
	private static final Duration OFFLINE_AFTER = Duration.ofSeconds(60);

	private final StringRedisTemplate redisTemplate;

	public Instant updateLocation(UUID riderId, double latitude, double longitude) {
		Instant updatedAt = Instant.now();
		try {
			Long added = redisTemplate.opsForGeo().add(
					LOCATIONS_KEY,
					new Point(longitude, latitude),
					riderId.toString());
			if (added == null) {
				throw new RiderLocationUnavailableException();
			}
			redisTemplate.opsForValue().set(
					heartbeatKey(riderId),
					Long.toString(updatedAt.toEpochMilli()),
					HEARTBEAT_TTL);
			return updatedAt;
		} catch (DataAccessException exception) {
			throw new RiderLocationUnavailableException(exception);
		}
	}

	public List<GeoRiderLocation> findNearby(double latitude, double longitude, double radiusKm) {
		try {
			GeoOperations<String, String> geoOperations = redisTemplate.opsForGeo();
			GeoResults<GeoLocation<String>> results = geoOperations.radius(
					LOCATIONS_KEY,
					new Circle(
							new Point(longitude, latitude),
							new Distance(radiusKm, Metrics.KILOMETERS)),
					RedisGeoCommands.GeoRadiusCommandArgs.newGeoRadiusArgs()
							.includeDistance()
							.sortAscending());
			if (results == null) {
				return List.of();
			}

			Instant offlineBefore = Instant.now().minus(OFFLINE_AFTER);
			List<GeoRiderLocation> nearbyRiders = new ArrayList<>();
			for (var result : results.getContent()) {
				UUID riderId = UUID.fromString(result.getContent().getName());
				String heartbeat = redisTemplate.opsForValue().get(heartbeatKey(riderId));
				if (heartbeat == null) {
					continue;
				}
				Instant lastPing = Instant.ofEpochMilli(Long.parseLong(heartbeat));
				if (lastPing.isBefore(offlineBefore)) {
					continue;
				}
				nearbyRiders.add(new GeoRiderLocation(
						riderId,
						result.getDistance().getValue()));
			}
			return List.copyOf(nearbyRiders);
		} catch (DataAccessException exception) {
			throw new RiderLocationUnavailableException(exception);
		}
	}

	public Optional<RiderCurrentLocation> findCurrentLocation(UUID riderId) {
		try {
			List<Point> positions = redisTemplate.opsForGeo()
					.position(LOCATIONS_KEY, riderId.toString());
			if (positions == null || positions.isEmpty() || positions.getFirst() == null) {
				return Optional.empty();
			}

			String heartbeat = redisTemplate.opsForValue().get(heartbeatKey(riderId));
			if (heartbeat == null) {
				return Optional.empty();
			}
			Instant updatedAt = Instant.ofEpochMilli(Long.parseLong(heartbeat));
			Instant now = Instant.now();
			if (updatedAt.isBefore(now.minus(OFFLINE_AFTER))
					|| updatedAt.isAfter(now.plusSeconds(5))) {
				return Optional.empty();
			}

			Point position = positions.getFirst();
			return Optional.of(new RiderCurrentLocation(
					position.getY(), position.getX(), updatedAt));
		} catch (DataAccessException exception) {
			throw new RiderLocationUnavailableException(exception);
		} catch (NumberFormatException | DateTimeException exception) {
			throw new RiderLocationUnavailableException(exception);
		}
	}

	private String heartbeatKey(UUID riderId) {
		return HEARTBEAT_KEY_PREFIX + riderId;
	}
}
