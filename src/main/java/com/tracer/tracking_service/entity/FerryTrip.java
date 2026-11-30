package com.tracer.tracking_service.entity;

import com.tracer.tracking_service.constant.TripStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

/**
 * Tracks an active or historical ferry run along a {@link FerryWay}.
 */
@Entity
@Table(
        name = "ferry_trip",
        indexes = {
                @Index(name = "idx_ferry_trip_way_status", columnList = "way_id,status"),
                @Index(name = "idx_ferry_trip_driver_status", columnList = "driver_id,status")
        }
)
@Getter
@Setter
@NoArgsConstructor
public class FerryTrip {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "way_id", nullable = false)
    private UUID wayId;

    @Column(name = "driver_id", nullable = false)
    private UUID driverId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private TripStatus status = TripStatus.IN_PROGRESS;

    @Column(name = "started_at", nullable = false, updatable = false)
    private Instant startedAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    @PrePersist
    public void onCreate() {
        if (startedAt == null) {
            startedAt = Instant.now();
        }
        if (status == null) {
            status = TripStatus.IN_PROGRESS;
        }
    }
}
