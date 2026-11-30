package com.tracer.tracking_service.dto;

import lombok.Builder;
import lombok.Getter;

import java.util.List;
import java.util.UUID;

@Getter
@Builder
public class WayPointResponse {
    private final UUID id;
    private final UUID wayId;
    private final int sequenceOrder;
    private final String name;
    private final String address;
    private final double latitude;
    private final double longitude;
    private final double radiusMeters;
    private final String scheduledTime;
    private final int employeeCount;
    private final List<UUID> employeeIds;
    private final List<UserContactDto> employees;
}
