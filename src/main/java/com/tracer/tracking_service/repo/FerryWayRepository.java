package com.tracer.tracking_service.repo;

import com.tracer.tracking_service.entity.FerryWay;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface FerryWayRepository extends JpaRepository<FerryWay, UUID> {
    boolean existsByCodeIgnoreCase(String code);
    Optional<FerryWay> findByCodeIgnoreCase(String code);
    List<FerryWay> findAllByOrderByCreatedAtDesc();
    List<FerryWay> findByDriverIdAndActiveTrueOrderByNameAsc(UUID driverId);
}
