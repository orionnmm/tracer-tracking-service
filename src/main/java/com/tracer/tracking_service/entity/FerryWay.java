package com.tracer.tracking_service.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

/**
 * Represents a ferry route ("way") managed by an admin, with an assigned driver and vehicle.
 */
@Entity
@Table(
        name = "ferry_way",
        uniqueConstraints = {
                @UniqueConstraint(name = "uk_ferry_way_code", columnNames = "code")
        },
        indexes = {
                @Index(name = "idx_ferry_way_driver", columnList = "driver_id,active")
        }
)
@Getter
@Setter
@NoArgsConstructor
public class FerryWay {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false, length = 50)
    private String code;

    @Column(nullable = false, length = 150)
    private String name;

    @Column(columnDefinition = "TEXT")
    private String description;

    @Column(name = "ferry_name", length = 120)
    private String ferryName;

    @Column(name = "vehicle_plate", length = 40)
    private String vehiclePlate;

    @Column(name = "driver_id")
    private UUID driverId;

    @Column(name = "estimated_speed_kmh", nullable = false)
    private double estimatedSpeedKmh = 30.0;

    @Column(name = "notify_before_minutes", nullable = false)
    private int notifyBeforeMinutes = 5;

    @Column(name = "pickup_start_time", length = 8)
    private String pickupStartTime;

    @Column(name = "pickup_end_time", length = 8)
    private String pickupEndTime;

    @Column(name = "dropoff_start_time", length = 8)
    private String dropoffStartTime;

    @Column(name = "dropoff_end_time", length = 8)
    private String dropoffEndTime;

    @Column(name = "schedule_timezone", nullable = false, length = 64)
    private String scheduleTimezone = "Asia/Yangon";

    @Column(nullable = false)
    private boolean active = true;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @PrePersist
    public void onCreate() {
        Instant now = Instant.now();
        createdAt = now;
        updatedAt = now;
    }

    @PreUpdate
    protected void onUpdate() {
        updatedAt = Instant.now();
    }
}
