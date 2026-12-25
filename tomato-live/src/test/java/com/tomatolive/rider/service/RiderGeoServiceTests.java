package com.tomatolive.rider.service;

import com.tomatolive.rider.exception.RiderLocationUnavailableException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.data.geo.Circle;
import org.springframework.data.geo.Distance;
import org.springframework.data.geo.GeoResult;
import org.springframework.data.geo.GeoResults;
import org.springframework.data.geo.Metrics;
import org.springframework.data.geo.Point;
import org.springframework.data.redis.connection.RedisGeoCommands;
import org.springframework.data.redis.connection.RedisGeoCommands.GeoLocation;
import org.springframework.data.redis.core.GeoOperations;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@SuppressWarnings("unchecked")
class RiderGeoServiceTests {
	private final StringRedisTemplate redisTemplate = mock(StringRedisTemplate.class);
	private final RiderGeoService riderGeoService = new RiderGeoService(redisTemplate);
	private GeoOperations<String, String> geoOperations;
	private ValueOperations<String, String> valueOperations;

	@BeforeEach
	void configureOperations() {
		geoOperations = mock(GeoOperations.class);
		valueOperations = mock(ValueOperations.class);
		when(redisTemplate.opsForGeo()).thenReturn(geoOperations);
		when(redisTemplate.opsForValue()).thenReturn(valueOperations);
	}

	@Test
	void storesGeoCoordinateAndHeartbeatInRedis() {
		UUID riderId = UUID.randomUUID();
		when(geoOperations.add(
				eq(RiderGeoService.LOCATIONS_KEY),
				any(Point.class),
				eq(riderId.toString()))).thenReturn(1L);

		Instant updatedAt = riderGeoService.updateLocation(riderId, 16.705, 74.2433);

		assertThat(updatedAt).isNotNull();
		org.mockito.ArgumentCaptor<Point> pointCaptor = org.mockito.ArgumentCaptor.forClass(Point.class);
		org.mockito.ArgumentCaptor<String> heartbeatCaptor = org.mockito.ArgumentCaptor.forClass(String.class);
		org.mockito.ArgumentCaptor<java.time.Duration> ttlCaptor =
				org.mockito.ArgumentCaptor.forClass(java.time.Duration.class);
		org.mockito.Mockito.verify(geoOperations).add(
				eq(RiderGeoService.LOCATIONS_KEY),
				pointCaptor.capture(),
				eq(riderId.toString()));
		assertThat(pointCaptor.getValue().getX()).isEqualTo(74.2433);
		assertThat(pointCaptor.getValue().getY()).isEqualTo(16.705);
		org.mockito.Mockito.verify(valueOperations).set(
				eq("tomato:riders:heartbeat:" + riderId),
				heartbeatCaptor.capture(),
				ttlCaptor.capture());
		assertThat(Long.parseLong(heartbeatCaptor.getValue())).isBetween(
				updatedAt.toEpochMilli() - 1,
				updatedAt.toEpochMilli() + 1);
		assertThat(ttlCaptor.getValue()).isEqualTo(java.time.Duration.ofSeconds(120));
	}

	@Test
	void reportsRedisConnectionFailureInsteadOfSuccess() {
		UUID riderId = UUID.randomUUID();
		when(geoOperations.add(
				eq(RiderGeoService.LOCATIONS_KEY),
				any(Point.class),
				eq(riderId.toString())))
				.thenThrow(new DataAccessResourceFailureException("redis unavailable"));

		assertThatThrownBy(() -> riderGeoService.updateLocation(riderId, 16.705, 74.2433))
				.isInstanceOf(RiderLocationUnavailableException.class);
	}

	@Test
	void excludesRidersWhoseHeartbeatIsOlderThanSixtySeconds() {
		UUID onlineRiderId = UUID.randomUUID();
		UUID offlineRiderId = UUID.randomUUID();
		@SuppressWarnings("unchecked")
		GeoResults<GeoLocation<String>> results =
				mock(GeoResults.class);
		GeoResult<GeoLocation<String>> online =
				geoResult(onlineRiderId, 0.4);
		GeoResult<GeoLocation<String>> offline =
				geoResult(offlineRiderId, 0.8);
		when(geoOperations.radius(
				eq(RiderGeoService.LOCATIONS_KEY),
				any(Circle.class),
				any(RedisGeoCommands.GeoRadiusCommandArgs.class)))
				.thenReturn(results);
		when(results.getContent()).thenReturn(List.of(online, offline));
		when(valueOperations.get("tomato:riders:heartbeat:" + onlineRiderId))
				.thenReturn(Long.toString(Instant.now().toEpochMilli()));
		when(valueOperations.get("tomato:riders:heartbeat:" + offlineRiderId))
				.thenReturn(Long.toString(Instant.now().minusSeconds(61).toEpochMilli()));

		List<GeoRiderLocation> nearby = riderGeoService.findNearby(16.705, 74.2433, 5);

		assertThat(nearby).containsExactly(new GeoRiderLocation(onlineRiderId, 0.4));
	}

	private GeoResult<GeoLocation<String>> geoResult(
			UUID riderId,
			double distanceKm) {
		var location = new GeoLocation<>(
				riderId.toString(),
				new Point(74.2433, 16.705));
		return new GeoResult<>(location, new Distance(distanceKm, Metrics.KILOMETERS));
	}
}
