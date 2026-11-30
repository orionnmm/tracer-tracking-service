package com.tracer.tracking_service.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class LiveLocationResponse {
    private UUID tripId;
    private UUID wayId;
    private String wayCode;
    private String wayName;
    private String ferryName;
    private String vehiclePlate;
    private UUID driverId;
    private String driverName;
    private double latitude;
    private double longitude;
    private double speedKmh;
    private double heading;
    private UUID nextPointId;
    private String nextPointName;
    private Integer nextPointEtaMinutes;
    private Instant updatedAt;
}
