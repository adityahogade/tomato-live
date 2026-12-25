package com.tomatolive.diagnostics;

import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/admin/diagnostics")
@RequiredArgsConstructor
public class RedisDiagnosticsController {

    private final RedisConnectionFactory redisConnectionFactory;

    @GetMapping("/redis")
    public ResponseEntity<Map<String, String>> checkRedis() {
        try (RedisConnection connection =
                     redisConnectionFactory.getConnection()) {

            String response = connection.ping();

            if ("PONG".equalsIgnoreCase(response)) {
                return ResponseEntity.ok(
                        Map.of("status", "UP", "redis", "PONG"));
            }

            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(Map.of("status", "DOWN"));

        } catch (DataAccessException | IllegalStateException ex) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(Map.of("status", "DOWN"));
        }
    }
}