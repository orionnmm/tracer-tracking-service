package com.tracer.tracking_service.dto;

import com.tracer.tracking_service.constant.TripStatus;
import lombok.Builder;
import lombok.Getter;

import java.time.Instant;
import java.util.UUID;

@Getter
@Builder
public class TripResponse {
    private final UUID id;
    private final UUID wayId;
    private final String wayName;
    private final UUID driverId;
    private final TripStatus status;
    private final Instant startedAt;
    private final Instant completedAt;
    private final LiveLocationResponse liveLocation;
}
