package com.tracer.tracking_service.repo;

import com.tracer.tracking_service.constant.TripStatus;
import com.tracer.tracking_service.entity.FerryTrip;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface FerryTripRepository extends JpaRepository<FerryTrip, UUID> {
    List<FerryTrip> findByStatusOrderByStartedAtDesc(TripStatus status);
    Optional<FerryTrip> findFirstByWayIdAndStatusOrderByStartedAtDesc(UUID wayId, TripStatus status);
    Optional<FerryTrip> findFirstByDriverIdAndStatusOrderByStartedAtDesc(UUID driverId, TripStatus status);
}
