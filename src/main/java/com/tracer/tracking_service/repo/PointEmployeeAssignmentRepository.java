package com.tracer.tracking_service.repo;

import com.tracer.tracking_service.entity.PointEmployeeAssignment;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PointEmployeeAssignmentRepository extends JpaRepository<PointEmployeeAssignment, UUID> {
    List<PointEmployeeAssignment> findByWayId(UUID wayId);
    List<PointEmployeeAssignment> findByPointId(UUID pointId);
    List<PointEmployeeAssignment> findByEmployeeId(UUID employeeId);
    Optional<PointEmployeeAssignment> findByPointIdAndEmployeeId(UUID pointId, UUID employeeId);
    boolean existsByPointIdAndEmployeeId(UUID pointId, UUID employeeId);
    void deleteByPointId(UUID pointId);
    void deleteByWayId(UUID wayId);
}
