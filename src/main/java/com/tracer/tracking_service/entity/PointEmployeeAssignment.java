package com.tracer.tracking_service.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

/**
 * Links an employee user to a specific {@link WayPoint} on a {@link FerryWay}.
 */
@Entity
@Table(
        name = "point_employee_assignment",
        uniqueConstraints = {
                @UniqueConstraint(
                        name = "uk_point_employee_assignment",
                        columnNames = {"point_id", "employee_id"}
                )
        },
        indexes = {
                @Index(name = "idx_point_assignment_employee", columnList = "employee_id"),
                @Index(name = "idx_point_assignment_way", columnList = "way_id")
        }
)
@Getter
@Setter
@NoArgsConstructor
public class PointEmployeeAssignment {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "way_id", nullable = false)
    private UUID wayId;

    @Column(name = "point_id", nullable = false)
    private UUID pointId;

    @Column(name = "employee_id", nullable = false)
    private UUID employeeId;

    @Column(name = "assigned_at", nullable = false, updatable = false)
    private Instant assignedAt;

    @PrePersist
    public void onCreate() {
        assignedAt = Instant.now();
    }
}
