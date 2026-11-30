package com.tracer.tracking_service.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public class WayPointRequest {

    @NotNull(message = "sequenceOrder is required")
    @Min(value = 1, message = "sequenceOrder must be at least 1")
    private Integer sequenceOrder;

    @NotBlank(message = "name is required")
    @Size(max = 150, message = "name must not exceed 150 characters")
    private String name;

    @Size(max = 300, message = "address must not exceed 300 characters")
    private String address;

    @NotNull(message = "latitude is required")
    @DecimalMin(value = "-90.0", message = "latitude must be >= -90")
    @DecimalMax(value = "90.0", message = "latitude must be <= 90")
    private Double latitude;

    @NotNull(message = "longitude is required")
    @DecimalMin(value = "-180.0", message = "longitude must be >= -180")
    @DecimalMax(value = "180.0", message = "longitude must be <= 180")
    private Double longitude;

    @Min(value = 20, message = "radiusMeters must be at least 20")
    private Double radiusMeters;

    @Size(max = 16, message = "scheduledTime must not exceed 16 characters")
    private String scheduledTime;
}
