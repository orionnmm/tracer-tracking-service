package com.tracer.tracking_service.dto;

import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
public class EmployeeMyWayResponse {
    private final WayResponse way;
    private final WayPointResponse myPoint;
    private final TripResponse activeTrip;
    private final LiveLocationResponse liveLocation;
}
