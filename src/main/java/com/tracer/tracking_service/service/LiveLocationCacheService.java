package com.tracer.tracking_service.service;

import com.tracer.tracking_service.dto.LiveLocationResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.util.Optional;
import java.util.UUID;

/**
 * Stores live ferry coordinates in Redis and manages 5-minute arrival alert deduplication locks.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class LiveLocationCacheService {

    private static final String LOCATION_PREFIX = "tracer:tracking:location:";
    private static final String ARRIVING_LOCK_PREFIX = "tracer:tracking:arriving-notified:";

    private final StringRedisTemplate redisTemplate;
    private final JsonMapper jsonMapper;

    @Value("${tracer.tracking.redis.location-ttl-seconds:900}")
    private long locationTtlSeconds = 900;

    @Value("${tracer.tracking.redis.arriving-dedupe-seconds:21600}")
    private long arrivingDedupeSeconds = 21600;

    public void saveLocation(LiveLocationResponse location) {
        String key = LOCATION_PREFIX + location.getTripId();
        String json = jsonMapper.writeValueAsString(location);
        redisTemplate.opsForValue().set(key, json, Duration.ofSeconds(locationTtlSeconds));
    }

    public Optional<LiveLocationResponse> getLocation(UUID tripId) {
        String raw = redisTemplate.opsForValue().get(LOCATION_PREFIX + tripId);
        if (raw == null || raw.isBlank()) {
            return Optional.empty();
        }
        try {
            return Optional.of(jsonMapper.readValue(raw, LiveLocationResponse.class));
        } catch (Exception ex) {
            log.warn("Failed to deserialize live location for tripId={}: {}", tripId, ex.getMessage());
            return Optional.empty();
        }
    }

    public void removeLocation(UUID tripId) {
        redisTemplate.delete(LOCATION_PREFIX + tripId);
    }

    public boolean tryClaimArrivingNotification(UUID tripId, UUID pointId) {
        String key = ARRIVING_LOCK_PREFIX + tripId + ":" + pointId;
        Boolean acquired = redisTemplate.opsForValue()
                .setIfAbsent(key, "1", Duration.ofSeconds(arrivingDedupeSeconds));
        return Boolean.TRUE.equals(acquired);
    }

    public boolean isAlreadyNotified(UUID tripId, UUID pointId) {
        String key = ARRIVING_LOCK_PREFIX + tripId + ":" + pointId;
        return Boolean.TRUE.equals(redisTemplate.hasKey(key));
    }
}
