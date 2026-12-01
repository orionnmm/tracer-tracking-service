package com.tracer.tracking_service.service;

import com.tracer.common.constant.TracerKafkaTopics;
import com.tracer.common.event.FerryArrivingSoonEvent;
import com.tracer.tracking_service.client.UserContactClient;
import com.tracer.tracking_service.constant.TripStatus;
import com.tracer.tracking_service.dto.LiveLocationResponse;
import com.tracer.tracking_service.dto.LocationUpdatePayload;
import com.tracer.tracking_service.dto.TripResponse;
import com.tracer.tracking_service.dto.UserContactDto;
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
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Coordinates ferry trips, real-time GPS ingestion (from MQTT or HTTP), Redis caching,
 * WebSocket broadcasts to the Admin Portal, and 5-minute ETA arrival alerts via Kafka.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TripTrackingService {

    private static final double EARTH_RADIUS_KM = 6371.0;

    private final FerryWayRepository wayRepository;
    private final WayPointRepository pointRepository;
    private final PointEmployeeAssignmentRepository assignmentRepository;
    private final FerryTripRepository tripRepository;
    private final LiveLocationCacheService liveLocationCacheService;
    private final UserContactClient userContactClient;
    private final KafkaTemplate<String, Object> kafkaTemplate;
    private final SimpMessagingTemplate messagingTemplate;

    @Transactional
    public TripResponse startTrip(UUID driverId, boolean isAdmin, UUID wayId) {
        FerryWay way = wayRepository.findById(wayId)
                .orElseThrow(() -> new ResourceNotFoundException("Way not found: " + wayId));
        if (!way.isActive()) {
            throw new ConflictException("Way is currently inactive: " + way.getCode());
        }
        if (!isAdmin && (way.getDriverId() == null || !way.getDriverId().equals(driverId))) {
            throw new AccessDeniedException("Driver is not assigned to way: " + way.getCode());
        }

        FerryTrip existing = tripRepository
                .findFirstByWayIdAndStatusOrderByStartedAtDesc(wayId, TripStatus.IN_PROGRESS)
                .orElse(null);
        if (existing != null) {
            return toTripResponse(existing, way.getName());
        }

        FerryTrip trip = new FerryTrip();
        trip.setWayId(wayId);
        trip.setDriverId(way.getDriverId() != null ? way.getDriverId() : driverId);
        trip.setStatus(TripStatus.IN_PROGRESS);
        trip.setStartedAt(Instant.now());
        FerryTrip saved = tripRepository.save(trip);
        return toTripResponse(saved, way.getName());
    }

    @Transactional
    public TripResponse completeTrip(UUID tripId, UUID callerId, boolean isAdmin) {
        FerryTrip trip = tripRepository.findById(tripId)
                .orElseThrow(() -> new ResourceNotFoundException("Trip not found: " + tripId));
        if (!isAdmin && !trip.getDriverId().equals(callerId)) {
            throw new AccessDeniedException("Only the assigned driver or an admin can complete this trip");
        }
        if (trip.getStatus() == TripStatus.IN_PROGRESS) {
            trip.setStatus(TripStatus.COMPLETED);
            trip.setCompletedAt(Instant.now());
            trip = tripRepository.save(trip);
        }
        liveLocationCacheService.removeLocation(tripId);

        String wayName = wayRepository.findById(trip.getWayId()).map(FerryWay::getName).orElse(null);
        return toTripResponse(trip, wayName);
    }

    @Transactional(readOnly = true)
    public LiveLocationResponse ingestLocation(UUID tripId, LocationUpdatePayload payload, UUID callerIdOrNull) {
        FerryTrip trip = tripRepository.findById(tripId)
                .orElseThrow(() -> new ResourceNotFoundException("Trip not found: " + tripId));
        if (trip.getStatus() != TripStatus.IN_PROGRESS) {
            throw new ConflictException("Trip is not in progress: " + tripId);
        }
        if (callerIdOrNull != null && !trip.getDriverId().equals(callerIdOrNull)) {
            throw new AccessDeniedException("Only the trip's driver may publish GPS locations");
        }

        FerryWay way = wayRepository.findById(trip.getWayId())
                .orElseThrow(() -> new ResourceNotFoundException("Way not found: " + trip.getWayId()));

        Instant now = payload.getTimestamp() != null ? payload.getTimestamp() : Instant.now();
        if (!ScheduleWindowEvaluator.isLocationSharingActive(way, now)) {
            if (callerIdOrNull != null) {
                throw new ConflictException(
                        "Location sharing is currently OFF outside pickup/drop-off time windows");
            }
            log.debug("Ignoring MQTT location outside pickup/drop-off window for tripId={} way={}",
                    tripId, way.getCode());
            return null;
        }

        List<WayPoint> points = pointRepository.findByWayIdOrderBySequenceOrderAsc(way.getId());

        double effectiveSpeedKmh = (payload.getSpeedKmh() != null && payload.getSpeedKmh() > 5.0)
                ? payload.getSpeedKmh()
                : way.getEstimatedSpeedKmh();

        String driverName = resolveDriverName(way.getDriverId());

        WayPoint nextPoint = null;
        Integer nextEtaMinutes = null;

        for (WayPoint point : points) {
            double distanceKm = haversineKm(
                    payload.getLatitude(), payload.getLongitude(),
                    point.getLatitude(), point.getLongitude()
            );
            int etaMinutes = Math.max(0, (int) Math.round((distanceKm / effectiveSpeedKmh) * 60.0));

            if (!liveLocationCacheService.isAlreadyNotified(tripId, point.getId())) {
                if (nextPoint == null || etaMinutes < nextEtaMinutes) {
                    nextPoint = point;
                    nextEtaMinutes = etaMinutes;
                }
            }

            if (etaMinutes <= way.getNotifyBeforeMinutes()
                    && liveLocationCacheService.tryClaimArrivingNotification(tripId, point.getId())) {
                emitFerryArrivingSoonEvent(trip, way, point, driverName, etaMinutes);
            }
        }

        Instant timestamp = payload.getTimestamp() != null ? payload.getTimestamp() : Instant.now();
        LiveLocationResponse liveLocation = LiveLocationResponse.builder()
                .tripId(trip.getId())
                .wayId(way.getId())
                .wayCode(way.getCode())
                .wayName(way.getName())
                .ferryName(way.getFerryName())
                .vehiclePlate(way.getVehiclePlate())
                .driverId(trip.getDriverId())
                .driverName(driverName)
                .latitude(payload.getLatitude())
                .longitude(payload.getLongitude())
                .speedKmh(payload.getSpeedKmh() != null ? payload.getSpeedKmh() : 0.0)
                .heading(payload.getHeading() != null ? payload.getHeading() : 0.0)
                .nextPointId(nextPoint != null ? nextPoint.getId() : null)
                .nextPointName(nextPoint != null ? nextPoint.getName() : null)
                .nextPointEtaMinutes(nextEtaMinutes)
                .updatedAt(timestamp)
                .build();

        liveLocationCacheService.saveLocation(liveLocation);
        messagingTemplate.convertAndSend("/topic/admin/fleet", liveLocation);
        messagingTemplate.convertAndSend("/topic/trips/" + tripId, liveLocation);
        return liveLocation;
    }

    @Transactional(readOnly = true)
    public List<LiveLocationResponse> getLiveFleetLocations() {
        List<FerryTrip> activeTrips = tripRepository.findByStatusOrderByStartedAtDesc(TripStatus.IN_PROGRESS);
        return activeTrips.stream()
                .map(trip -> liveLocationCacheService.getLocation(trip.getId())
                        .orElseGet(() -> fallbackLocationWithoutCoords(trip)))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<TripResponse> getActiveTrips() {
        Map<UUID, String> wayNames = wayRepository.findAll().stream()
                .collect(java.util.stream.Collectors.toMap(FerryWay::getId, FerryWay::getName));
        return tripRepository.findByStatusOrderByStartedAtDesc(TripStatus.IN_PROGRESS).stream()
                .map(trip -> toTripResponse(trip, wayNames.get(trip.getWayId())))
                .toList();
    }

    private void emitFerryArrivingSoonEvent(
            FerryTrip trip,
            FerryWay way,
            WayPoint point,
            String driverName,
            int etaMinutes
    ) {
        List<UUID> employeeIds = assignmentRepository.findByPointId(point.getId()).stream()
                .map(PointEmployeeAssignment::getEmployeeId)
                .distinct()
                .toList();

        if (employeeIds.isEmpty()) {
            return;
        }

        FerryArrivingSoonEvent event = new FerryArrivingSoonEvent(
                UUID.randomUUID(),
                "FERRY_ARRIVING_SOON",
                Instant.now(),
                trip.getId(),
                way.getId(),
                way.getName(),
                point.getId(),
                point.getName(),
                trip.getDriverId(),
                driverName,
                Math.max(1, etaMinutes),
                Instant.now().plusSeconds(Math.max(1, etaMinutes) * 60L),
                employeeIds
        );

        kafkaTemplate.send(TracerKafkaTopics.FERRY_ARRIVING_SOON, trip.getId().toString(), event)
                .whenComplete((res, ex) -> {
                    if (ex != null) {
                        log.error("Failed to publish FerryArrivingSoonEvent for tripId={} pointId={}",
                                trip.getId(), point.getId(), ex);
                    } else {
                        log.info("Published FerryArrivingSoonEvent tripId={} pointId={} etaMin={} employees={}",
                                trip.getId(), point.getId(), etaMinutes, employeeIds.size());
                    }
                });
    }

    private String resolveDriverName(UUID driverId) {
        if (driverId == null) {
            return null;
        }
        Map<UUID, UserContactDto> contacts = userContactClient.fetchContactsByIds(List.of(driverId));
        UserContactDto driver = contacts.get(driverId);
        return driver != null ? driver.getFullName() : null;
    }

    private LiveLocationResponse fallbackLocationWithoutCoords(FerryTrip trip) {
        FerryWay way = wayRepository.findById(trip.getWayId()).orElse(null);
        return LiveLocationResponse.builder()
                .tripId(trip.getId())
                .wayId(trip.getWayId())
                .wayCode(way != null ? way.getCode() : null)
                .wayName(way != null ? way.getName() : null)
                .ferryName(way != null ? way.getFerryName() : null)
                .vehiclePlate(way != null ? way.getVehiclePlate() : null)
                .driverId(trip.getDriverId())
                .updatedAt(trip.getStartedAt())
                .build();
    }

    private TripResponse toTripResponse(FerryTrip trip, String wayName) {
        return TripResponse.builder()
                .id(trip.getId())
                .wayId(trip.getWayId())
                .wayName(wayName)
                .driverId(trip.getDriverId())
                .status(trip.getStatus())
                .startedAt(trip.getStartedAt())
                .completedAt(trip.getCompletedAt())
                .liveLocation(liveLocationCacheService.getLocation(trip.getId()).orElse(null))
                .build();
    }

    static double haversineKm(double lat1, double lon1, double lat2, double lon2) {
        double dLat = Math.toRadians(lat2 - lat1);
        double dLon = Math.toRadians(lon2 - lon1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        double c = 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
        return EARTH_RADIUS_KM * c;
    }
}
