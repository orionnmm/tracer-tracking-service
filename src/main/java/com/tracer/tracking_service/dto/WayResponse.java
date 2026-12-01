package com.tracer.tracking_service.dto;

import lombok.Builder;
import lombok.Getter;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Getter
@Builder
public class WayResponse {
    private final UUID id;
    private final String code;
    private final String name;
    private final String description;
    private final String ferryName;
    private final String vehiclePlate;
    private final UUID driverId;
    private final UserContactDto driver;
    private final double estimatedSpeedKmh;
    private final int notifyBeforeMinutes;
    private final String pickupStartTime;
    private final String pickupEndTime;
    private final String dropoffStartTime;
    private final String dropoffEndTime;
    private final String scheduleTimezone;
    private final boolean locationSharingActiveNow;
    private final String activeWindowType;
    private final boolean active;
    private final int pointCount;
    private final int totalEmployees;
    private final List<WayPointResponse> points;
    private final Instant createdAt;
    private final Instant updatedAt;
}
