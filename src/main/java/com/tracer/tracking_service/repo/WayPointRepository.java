package com.tracer.tracking_service.repo;

import com.tracer.tracking_service.entity.WayPoint;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface WayPointRepository extends JpaRepository<WayPoint, UUID> {
    List<WayPoint> findByWayIdOrderBySequenceOrderAsc(UUID wayId);
    Optional<WayPoint> findByIdAndWayId(UUID id, UUID wayId);
    void deleteByWayId(UUID wayId);
}
