package com.tracer.tracking_service.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.UUID;

@Getter
@Setter
@NoArgsConstructor
public class WayRequest {

    @NotBlank(message = "code is required")
    @Size(max = 50, message = "code must not exceed 50 characters")
    private String code;

    @NotBlank(message = "name is required")
    @Size(max = 150, message = "name must not exceed 150 characters")
    private String name;

    @Size(max = 2000, message = "description must not exceed 2000 characters")
    private String description;

    @Size(max = 120, message = "ferryName must not exceed 120 characters")
    private String ferryName;

    @Size(max = 40, message = "vehiclePlate must not exceed 40 characters")
    private String vehiclePlate;

    private UUID driverId;

    @Min(value = 5, message = "estimatedSpeedKmh must be at least 5")
    @Max(value = 150, message = "estimatedSpeedKmh must not exceed 150")
    private Double estimatedSpeedKmh;

    @Min(value = 1, message = "notifyBeforeMinutes must be at least 1")
    @Max(value = 60, message = "notifyBeforeMinutes must not exceed 60")
    private Integer notifyBeforeMinutes;

    @Pattern(regexp = "^([01]\\d|2[0-3]):[0-5]\\d$", message = "pickupStartTime must use HH:mm format")
    private String pickupStartTime;

    @Pattern(regexp = "^([01]\\d|2[0-3]):[0-5]\\d$", message = "pickupEndTime must use HH:mm format")
    private String pickupEndTime;

    @Pattern(regexp = "^([01]\\d|2[0-3]):[0-5]\\d$", message = "dropoffStartTime must use HH:mm format")
    private String dropoffStartTime;

    @Pattern(regexp = "^([01]\\d|2[0-3]):[0-5]\\d$", message = "dropoffEndTime must use HH:mm format")
    private String dropoffEndTime;

    @Size(max = 64, message = "scheduleTimezone must not exceed 64 characters")
    private String scheduleTimezone;

    private Boolean active;
}
