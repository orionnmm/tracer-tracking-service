package com.tracer.tracking_service.service;

import com.tracer.tracking_service.client.UserContactClient;
import com.tracer.tracking_service.constant.TripStatus;
import com.tracer.tracking_service.dto.EmployeeMyWayResponse;
import com.tracer.tracking_service.dto.LiveLocationResponse;
import com.tracer.tracking_service.dto.TripResponse;
import com.tracer.tracking_service.dto.UserContactDto;
import com.tracer.tracking_service.dto.WayPointRequest;
import com.tracer.tracking_service.dto.WayPointResponse;
import com.tracer.tracking_service.dto.WayRequest;
import com.tracer.tracking_service.dto.WayResponse;
import com.tracer.tracking_service.entity.FerryTrip;
import com.tracer.tracking_service.entity.FerryWay;
import com.tracer.tracking_service.entity.PointEmployeeAssignment;
import com.tracer.tracking_service.entity.WayPoint;
import com.tracer.tracking_service.exception.ConflictException;
import com.tracer.tracking_service.exception.ResourceNotFoundException;
import com.tracer.tracking_service.repo.FerryTripRepository;
import com.tracer.tracking_service.repo.FerryWayRepository;
import com.tracer.tracking_service.repo.PointEmployeeAssignmentRepository;
import com.tracer.tracking_service.repo.WayPointRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Manages ferry routes ("ways"), ordered pickup points, employee-to-point assignments,
 * and role-scoped views for admins, drivers, and employees.
 */
@Service
@RequiredArgsConstructor
public class WayManagementService {

    private final FerryWayRepository wayRepository;
    private final WayPointRepository pointRepository;
    private final PointEmployeeAssignmentRepository assignmentRepository;
    private final FerryTripRepository tripRepository;
    private final UserContactClient userContactClient;
    private final LiveLocationCacheService liveLocationCacheService;

    @Transactional
    public WayResponse createWay(WayRequest request) {
        String code = request.getCode().trim();
        if (wayRepository.existsByCodeIgnoreCase(code)) {
            throw new ConflictException("Way already exists with code: " + code);
        }

        FerryWay way = new FerryWay();
        applyWayFields(way, request);
        FerryWay saved = wayRepository.save(way);
        return buildWayResponse(saved, true);
    }

    @Transactional
    public WayResponse updateWay(UUID wayId, WayRequest request) {
        FerryWay way = findWayOrThrow(wayId);
        String newCode = request.getCode().trim();
        if (!way.getCode().equalsIgnoreCase(newCode) && wayRepository.existsByCodeIgnoreCase(newCode)) {
            throw new ConflictException("Way already exists with code: " + newCode);
        }

        applyWayFields(way, request);
        FerryWay saved = wayRepository.save(way);
        return buildWayResponse(saved, true);
    }

    @Transactional
    public void deleteWay(UUID wayId) {
        FerryWay way = findWayOrThrow(wayId);
        assignmentRepository.deleteByWayId(wayId);
        pointRepository.deleteByWayId(wayId);
        wayRepository.delete(way);
    }

    @Transactional(readOnly = true)
    public List<WayResponse> listAllWays(boolean hydrateContacts) {
        return wayRepository.findAllByOrderByCreatedAtDesc().stream()
                .map(way -> buildWayResponse(way, hydrateContacts))
                .toList();
    }

    @Transactional(readOnly = true)
    public WayResponse getWay(UUID wayId, boolean hydrateContacts) {
        return buildWayResponse(findWayOrThrow(wayId), hydrateContacts);
    }

    @Transactional
    public WayPointResponse addPoint(UUID wayId, WayPointRequest request) {
        findWayOrThrow(wayId);
        WayPoint point = new WayPoint();
        point.setWayId(wayId);
        applyPointFields(point, request);
        WayPoint saved = pointRepository.save(point);
        return buildPointResponse(saved, List.of(), Map.of());
    }

    @Transactional
    public WayPointResponse updatePoint(UUID wayId, UUID pointId, WayPointRequest request) {
        WayPoint point = pointRepository.findByIdAndWayId(pointId, wayId)
                .orElseThrow(() -> new ResourceNotFoundException("Pickup point not found: " + pointId));
        applyPointFields(point, request);
        WayPoint saved = pointRepository.save(point);
        List<PointEmployeeAssignment> assignments = assignmentRepository.findByPointId(pointId);
        List<UUID> employeeIds = assignments.stream().map(PointEmployeeAssignment::getEmployeeId).toList();
        Map<UUID, UserContactDto> contacts = userContactClient.fetchContactsByIds(employeeIds);
        return buildPointResponse(saved, employeeIds, contacts);
    }

    @Transactional
    public void deletePoint(UUID wayId, UUID pointId) {
        WayPoint point = pointRepository.findByIdAndWayId(pointId, wayId)
                .orElseThrow(() -> new ResourceNotFoundException("Pickup point not found: " + pointId));
        assignmentRepository.deleteByPointId(pointId);
        pointRepository.delete(point);
    }

    @Transactional
    public WayPointResponse assignEmployeesToPoint(UUID wayId, UUID pointId, List<UUID> employeeIds) {
        WayPoint point = pointRepository.findByIdAndWayId(pointId, wayId)
                .orElseThrow(() -> new ResourceNotFoundException("Pickup point not found: " + pointId));

        for (UUID employeeId : new LinkedHashSet<>(employeeIds)) {
            if (!assignmentRepository.existsByPointIdAndEmployeeId(pointId, employeeId)) {
                PointEmployeeAssignment assignment = new PointEmployeeAssignment();
                assignment.setWayId(wayId);
                assignment.setPointId(pointId);
                assignment.setEmployeeId(employeeId);
                assignmentRepository.save(assignment);
            }
        }

        List<UUID> currentEmployeeIds = assignmentRepository.findByPointId(pointId).stream()
                .map(PointEmployeeAssignment::getEmployeeId)
                .toList();
        Map<UUID, UserContactDto> contacts = userContactClient.fetchContactsByIds(currentEmployeeIds);
        return buildPointResponse(point, currentEmployeeIds, contacts);
    }

    @Transactional
    public void removeEmployeeFromPoint(UUID wayId, UUID pointId, UUID employeeId) {
        pointRepository.findByIdAndWayId(pointId, wayId)
                .orElseThrow(() -> new ResourceNotFoundException("Pickup point not found: " + pointId));
        PointEmployeeAssignment assignment = assignmentRepository
                .findByPointIdAndEmployeeId(pointId, employeeId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Employee assignment not found for pointId=" + pointId + " employeeId=" + employeeId));
        assignmentRepository.delete(assignment);
    }

    @Transactional(readOnly = true)
    public List<WayResponse> getDriverActiveWays(UUID driverId) {
        return wayRepository.findByDriverIdAndActiveTrueOrderByNameAsc(driverId).stream()
                .map(way -> buildWayResponse(way, true))
                .toList();
    }

    @Transactional(readOnly = true)
    public EmployeeMyWayResponse getEmployeeMyWay(UUID employeeId) {
        List<PointEmployeeAssignment> assignments = assignmentRepository.findByEmployeeId(employeeId);
        if (assignments.isEmpty()) {
            throw new ResourceNotFoundException("No pickup point assigned for employee: " + employeeId);
        }
        PointEmployeeAssignment assignment = assignments.get(0);
        FerryWay way = findWayOrThrow(assignment.getWayId());
        WayResponse wayResponse = buildWayResponse(way, true);

        WayPointResponse myPoint = wayResponse.getPoints().stream()
                .filter(p -> p.getId().equals(assignment.getPointId()))
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Assigned pickup point not found: " + assignment.getPointId()));

        FerryTrip activeTrip = tripRepository
                .findFirstByWayIdAndStatusOrderByStartedAtDesc(way.getId(), TripStatus.IN_PROGRESS)
                .orElse(null);

        LiveLocationResponse liveLocation = activeTrip != null
                ? liveLocationCacheService.getLocation(activeTrip.getId()).orElse(null)
                : null;

        TripResponse tripResponse = activeTrip != null
                ? TripResponse.builder()
                        .id(activeTrip.getId())
                        .wayId(activeTrip.getWayId())
                        .wayName(way.getName())
                        .driverId(activeTrip.getDriverId())
                        .status(activeTrip.getStatus())
                        .startedAt(activeTrip.getStartedAt())
                        .completedAt(activeTrip.getCompletedAt())
                        .liveLocation(liveLocation)
                        .build()
                : null;

        return EmployeeMyWayResponse.builder()
                .way(wayResponse)
                .myPoint(myPoint)
                .activeTrip(tripResponse)
                .liveLocation(liveLocation)
                .build();
    }

    private FerryWay findWayOrThrow(UUID wayId) {
        return wayRepository.findById(wayId)
                .orElseThrow(() -> new ResourceNotFoundException("Way not found: " + wayId));
    }

    private void applyWayFields(FerryWay way, WayRequest request) {
        String pickupStart = trimToNull(request.getPickupStartTime());
        String pickupEnd = trimToNull(request.getPickupEndTime());
        String dropoffStart = trimToNull(request.getDropoffStartTime());
        String dropoffEnd = trimToNull(request.getDropoffEndTime());
        String timezone = trimToNull(request.getScheduleTimezone());
        ScheduleWindowEvaluator.validateScheduleConfig(pickupStart, pickupEnd, dropoffStart, dropoffEnd, timezone);

        way.setCode(request.getCode().trim());
        way.setName(request.getName().trim());
        way.setDescription(trimToNull(request.getDescription()));
        way.setFerryName(trimToNull(request.getFerryName()));
        way.setVehiclePlate(trimToNull(request.getVehiclePlate()));
        way.setDriverId(request.getDriverId());
        if (request.getEstimatedSpeedKmh() != null) {
            way.setEstimatedSpeedKmh(request.getEstimatedSpeedKmh());
        }
        if (request.getNotifyBeforeMinutes() != null) {
            way.setNotifyBeforeMinutes(request.getNotifyBeforeMinutes());
        }
        way.setPickupStartTime(pickupStart);
        way.setPickupEndTime(pickupEnd);
        way.setDropoffStartTime(dropoffStart);
        way.setDropoffEndTime(dropoffEnd);
        if (timezone != null) {
            way.setScheduleTimezone(timezone);
        }
        if (request.getActive() != null) {
            way.setActive(request.getActive());
        }
    }

    private String trimToNull(String value) {
        return (value == null || value.isBlank()) ? null : value.trim();
    }

    private void applyPointFields(WayPoint point, WayPointRequest request) {
        point.setSequenceOrder(request.getSequenceOrder());
        point.setName(request.getName().trim());
        point.setAddress(request.getAddress() != null ? request.getAddress().trim() : null);
        point.setLatitude(request.getLatitude());
        point.setLongitude(request.getLongitude());
        if (request.getRadiusMeters() != null) {
            point.setRadiusMeters(request.getRadiusMeters());
        }
        point.setScheduledTime(request.getScheduledTime() != null ? request.getScheduledTime().trim() : null);
    }

    private WayResponse buildWayResponse(FerryWay way, boolean hydrateContacts) {
        List<WayPoint> points = pointRepository.findByWayIdOrderBySequenceOrderAsc(way.getId());
        List<PointEmployeeAssignment> assignments = assignmentRepository.findByWayId(way.getId());

        Map<UUID, List<UUID>> employeesByPoint = assignments.stream()
                .collect(Collectors.groupingBy(
                        PointEmployeeAssignment::getPointId,
                        Collectors.mapping(PointEmployeeAssignment::getEmployeeId, Collectors.toList())
                ));

        Set<UUID> allUserIds = new LinkedHashSet<>();
        if (way.getDriverId() != null) {
            allUserIds.add(way.getDriverId());
        }
        assignments.forEach(a -> allUserIds.add(a.getEmployeeId()));

        Map<UUID, UserContactDto> contacts = hydrateContacts && !allUserIds.isEmpty()
                ? userContactClient.fetchContactsByIds(allUserIds)
                : Map.of();

        List<WayPointResponse> pointResponses = points.stream()
                .map(p -> buildPointResponse(
                        p,
                        employeesByPoint.getOrDefault(p.getId(), List.of()),
                        contacts
                ))
                .toList();

        int totalEmployees = (int) assignments.stream()
                .map(PointEmployeeAssignment::getEmployeeId)
                .distinct()
                .count();

        return WayResponse.builder()
                .id(way.getId())
                .code(way.getCode())
                .name(way.getName())
                .description(way.getDescription())
                .ferryName(way.getFerryName())
                .vehiclePlate(way.getVehiclePlate())
                .driverId(way.getDriverId())
                .driver(way.getDriverId() != null ? contacts.get(way.getDriverId()) : null)
                .estimatedSpeedKmh(way.getEstimatedSpeedKmh())
                .notifyBeforeMinutes(way.getNotifyBeforeMinutes())
                .pickupStartTime(way.getPickupStartTime())
                .pickupEndTime(way.getPickupEndTime())
                .dropoffStartTime(way.getDropoffStartTime())
                .dropoffEndTime(way.getDropoffEndTime())
                .scheduleTimezone(way.getScheduleTimezone())
                .locationSharingActiveNow(ScheduleWindowEvaluator.isLocationSharingActive(way, java.time.Instant.now()))
                .activeWindowType(ScheduleWindowEvaluator.resolveActiveWindow(way, java.time.Instant.now()))
                .active(way.isActive())
                .pointCount(pointResponses.size())
                .totalEmployees(totalEmployees)
                .points(pointResponses)
                .createdAt(way.getCreatedAt())
                .updatedAt(way.getUpdatedAt())
                .build();
    }

    private WayPointResponse buildPointResponse(
            WayPoint point,
            List<UUID> employeeIds,
            Map<UUID, UserContactDto> contacts
    ) {
        List<UserContactDto> hydrated = employeeIds.stream()
                .map(contacts::get)
                .filter(java.util.Objects::nonNull)
                .toList();
        return WayPointResponse.builder()
                .id(point.getId())
                .wayId(point.getWayId())
                .sequenceOrder(point.getSequenceOrder())
                .name(point.getName())
                .address(point.getAddress())
                .latitude(point.getLatitude())
                .longitude(point.getLongitude())
                .radiusMeters(point.getRadiusMeters())
                .scheduledTime(point.getScheduledTime())
                .employeeCount(employeeIds.size())
                .employeeIds(employeeIds)
                .employees(hydrated)
                .build();
    }
}
