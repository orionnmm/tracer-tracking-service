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
import com.tracer.tracking_service.repo.FerryTripRepository;
import com.tracer.tracking_service.repo.FerryWayRepository;
import com.tracer.tracking_service.repo.PointEmployeeAssignmentRepository;
import com.tracer.tracking_service.repo.WayPointRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.security.access.AccessDeniedException;

import java.time.Instant;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TripTrackingServiceTest {

    @Mock
    private FerryWayRepository wayRepository;

    @Mock
    private WayPointRepository pointRepository;

    @Mock
    private PointEmployeeAssignmentRepository assignmentRepository;

    @Mock
    private FerryTripRepository tripRepository;

    @Mock
    private LiveLocationCacheService liveLocationCacheService;

    @Mock
    private UserContactClient userContactClient;

    @Mock
    private KafkaTemplate<String, Object> kafkaTemplate;

    @Mock
    private SimpMessagingTemplate messagingTemplate;

    @InjectMocks
    private TripTrackingService tripTrackingService;

    private UUID wayId;
    private UUID driverId;
    private UUID tripId;
    private FerryWay way;
    private FerryTrip activeTrip;

    @BeforeEach
    void setUp() {
        wayId = UUID.randomUUID();
        driverId = UUID.randomUUID();
        tripId = UUID.randomUUID();

        way = new FerryWay();
        way.setId(wayId);
        way.setCode("WAY-01");
        way.setName("Downtown Ferry");
        way.setDriverId(driverId);
        way.setEstimatedSpeedKmh(30.0);
        way.setNotifyBeforeMinutes(5);
        way.setActive(true);

        activeTrip = new FerryTrip();
        activeTrip.setId(tripId);
        activeTrip.setWayId(wayId);
        activeTrip.setDriverId(driverId);
        activeTrip.setStatus(TripStatus.IN_PROGRESS);
        activeTrip.setStartedAt(Instant.now());

        lenient().when(kafkaTemplate.send(any(), any(), any()))
                .thenReturn(CompletableFuture.completedFuture(null));
    }

    @Test
    void startTripRejectsUnassignedDriverAndReusesExistingActiveTrip() {
        UUID otherDriver = UUID.randomUUID();
        when(wayRepository.findById(wayId)).thenReturn(Optional.of(way));

        assertThrows(AccessDeniedException.class, () ->
                tripTrackingService.startTrip(otherDriver, false, wayId));

        when(tripRepository.findFirstByWayIdAndStatusOrderByStartedAtDesc(wayId, TripStatus.IN_PROGRESS))
                .thenReturn(Optional.of(activeTrip));
        when(liveLocationCacheService.getLocation(tripId)).thenReturn(Optional.empty());

        TripResponse response = tripTrackingService.startTrip(driverId, false, wayId);
        assertEquals(tripId, response.getId());
        verify(tripRepository, never()).save(any());
    }

    @Test
    void ingestLocationRejectsHttpOutsideScheduleAndDropsMqttOutsideSchedule() {
        way.setPickupStartTime("07:00");
        way.setPickupEndTime("09:00");
        way.setScheduleTimezone("Asia/Yangon");

        LocationUpdatePayload middayPayload = new LocationUpdatePayload(
                16.82, 96.13, 30.0, 90.0,
                ZonedDateTime.parse("2026-12-01T12:00:00+06:30").toInstant()
        );

        when(tripRepository.findById(tripId)).thenReturn(Optional.of(activeTrip));
        when(wayRepository.findById(wayId)).thenReturn(Optional.of(way));

        assertThrows(ConflictException.class, () ->
                tripTrackingService.ingestLocation(tripId, middayPayload, driverId));

        LiveLocationResponse mqttResult = tripTrackingService.ingestLocation(tripId, middayPayload, null);
        assertNull(mqttResult);
        verify(liveLocationCacheService, never()).saveLocation(any());
    }

    @Test
    void ingestLocationCachesBroadcastsAndEmitsArrivingSoonKafkaEvent() {
        UUID pointId = UUID.randomUUID();
        UUID empId = UUID.randomUUID();

        WayPoint point = new WayPoint();
        point.setId(pointId);
        point.setWayId(wayId);
        point.setSequenceOrder(1);
        point.setName("Hledan");
        // ~1.0 km away at 30 km/h -> ETA ~2 min <= notifyBeforeMinutes (5)
        point.setLatitude(16.8280);
        point.setLongitude(96.1310);

        PointEmployeeAssignment assignment = new PointEmployeeAssignment();
        assignment.setWayId(wayId);
        assignment.setPointId(pointId);
        assignment.setEmployeeId(empId);

        LocationUpdatePayload payload = new LocationUpdatePayload(
                16.8200, 96.1310, 30.0, 45.0, Instant.now()
        );

        when(tripRepository.findById(tripId)).thenReturn(Optional.of(activeTrip));
        when(wayRepository.findById(wayId)).thenReturn(Optional.of(way));
        when(pointRepository.findByWayIdOrderBySequenceOrderAsc(wayId)).thenReturn(List.of(point));
        when(userContactClient.fetchContactsByIds(List.of(driverId))).thenReturn(Map.of(
                driverId, UserContactDto.builder().userId(driverId).fullName("Kyaw Kyaw").build()
        ));
        when(liveLocationCacheService.isAlreadyNotified(tripId, pointId)).thenReturn(false);
        when(liveLocationCacheService.tryClaimArrivingNotification(tripId, pointId)).thenReturn(true);
        when(assignmentRepository.findByPointId(pointId)).thenReturn(List.of(assignment));

        LiveLocationResponse result = tripTrackingService.ingestLocation(tripId, payload, driverId);

        assertNotNull(result);
        assertEquals("Kyaw Kyaw", result.getDriverName());
        assertEquals(pointId, result.getNextPointId());
        assertEquals(2, result.getNextPointEtaMinutes());

        verify(liveLocationCacheService).saveLocation(result);
        verify(messagingTemplate).convertAndSend("/topic/admin/fleet", result);
        verify(messagingTemplate).convertAndSend("/topic/trips/" + tripId, result);

        ArgumentCaptor<FerryArrivingSoonEvent> eventCaptor = ArgumentCaptor.forClass(FerryArrivingSoonEvent.class);
        verify(kafkaTemplate).send(eq(TracerKafkaTopics.FERRY_ARRIVING_SOON), eq(tripId.toString()), eventCaptor.capture());
        assertEquals(List.of(empId), eventCaptor.getValue().employeeIds());
        assertEquals(2, eventCaptor.getValue().estimatedArrivalMinutes());
    }

    @Test
    void completeTripMarksCompletedAndClearsRedisCache() {
        when(tripRepository.findById(tripId)).thenReturn(Optional.of(activeTrip));
        when(tripRepository.save(any(FerryTrip.class))).thenAnswer(inv -> inv.getArgument(0));
        when(wayRepository.findById(wayId)).thenReturn(Optional.of(way));
        when(liveLocationCacheService.getLocation(tripId)).thenReturn(Optional.empty());

        TripResponse response = tripTrackingService.completeTrip(tripId, driverId, false);

        assertEquals(TripStatus.COMPLETED, response.getStatus());
        assertNotNull(response.getCompletedAt());
        verify(liveLocationCacheService).removeLocation(tripId);
    }
}
