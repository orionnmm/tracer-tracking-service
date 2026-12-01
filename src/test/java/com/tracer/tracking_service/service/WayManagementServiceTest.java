package com.tracer.tracking_service.service;

import com.tracer.tracking_service.client.UserContactClient;
import com.tracer.tracking_service.constant.TripStatus;
import com.tracer.tracking_service.dto.EmployeeMyWayResponse;
import com.tracer.tracking_service.dto.LiveLocationResponse;
import com.tracer.tracking_service.dto.UserContactDto;
import com.tracer.tracking_service.dto.WayPointResponse;
import com.tracer.tracking_service.dto.WayRequest;
import com.tracer.tracking_service.dto.WayResponse;
import com.tracer.tracking_service.entity.FerryTrip;
import com.tracer.tracking_service.entity.FerryWay;
import com.tracer.tracking_service.entity.PointEmployeeAssignment;
import com.tracer.tracking_service.entity.WayPoint;
import com.tracer.tracking_service.exception.ConflictException;
import com.tracer.tracking_service.repo.FerryTripRepository;
import com.tracer.tracking_service.repo.FerryWayRepository;
import com.tracer.tracking_service.repo.PointEmployeeAssignmentRepository;
import com.tracer.tracking_service.repo.WayPointRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class WayManagementServiceTest {

    @Mock
    private FerryWayRepository wayRepository;

    @Mock
    private WayPointRepository pointRepository;

    @Mock
    private PointEmployeeAssignmentRepository assignmentRepository;

    @Mock
    private FerryTripRepository tripRepository;

    @Mock
    private UserContactClient userContactClient;

    @Mock
    private LiveLocationCacheService liveLocationCacheService;

    @InjectMocks
    private WayManagementService wayManagementService;

    @Test
    void createWayRejectsDuplicateCode() {
        WayRequest request = new WayRequest();
        request.setCode("WAY-DUP");
        request.setName("Duplicate");

        when(wayRepository.existsByCodeIgnoreCase("WAY-DUP")).thenReturn(true);

        assertThrows(ConflictException.class, () -> wayManagementService.createWay(request));
    }

    @Test
    void assignEmployeesToPointDeduplicatesAndHydratesContacts() {
        UUID wayId = UUID.randomUUID();
        UUID pointId = UUID.randomUUID();
        UUID empId = UUID.randomUUID();

        WayPoint point = new WayPoint();
        point.setId(pointId);
        point.setWayId(wayId);
        point.setSequenceOrder(1);
        point.setName("Stop A");
        point.setLatitude(16.8);
        point.setLongitude(96.1);

        PointEmployeeAssignment savedAssignment = new PointEmployeeAssignment();
        savedAssignment.setWayId(wayId);
        savedAssignment.setPointId(pointId);
        savedAssignment.setEmployeeId(empId);

        when(pointRepository.findByIdAndWayId(pointId, wayId)).thenReturn(Optional.of(point));
        when(assignmentRepository.existsByPointIdAndEmployeeId(pointId, empId)).thenReturn(false);
        when(assignmentRepository.findByPointId(pointId)).thenReturn(List.of(savedAssignment));
        when(userContactClient.fetchContactsByIds(List.of(empId))).thenReturn(Map.of(
                empId, UserContactDto.builder().userId(empId).fullName("Bob").build()
        ));

        WayPointResponse response = wayManagementService.assignEmployeesToPoint(wayId, pointId, List.of(empId, empId));

        verify(assignmentRepository, times(1)).save(any(PointEmployeeAssignment.class));
        assertEquals(1, response.getEmployeeCount());
        assertEquals("Bob", response.getEmployees().get(0).getFullName());
    }

    @Test
    void getEmployeeMyWayReturnsAssignedWayPointActiveTripAndLiveLocation() {
        UUID empId = UUID.randomUUID();
        UUID driverId = UUID.randomUUID();
        UUID wayId = UUID.randomUUID();
        UUID pointId = UUID.randomUUID();
        UUID tripId = UUID.randomUUID();

        PointEmployeeAssignment assignment = new PointEmployeeAssignment();
        assignment.setWayId(wayId);
        assignment.setPointId(pointId);
        assignment.setEmployeeId(empId);

        FerryWay way = new FerryWay();
        way.setId(wayId);
        way.setCode("WAY-01");
        way.setName("Main Route");
        way.setDriverId(driverId);

        WayPoint point = new WayPoint();
        point.setId(pointId);
        point.setWayId(wayId);
        point.setSequenceOrder(1);
        point.setName("Pickup 1");
        point.setLatitude(16.81);
        point.setLongitude(96.13);

        FerryTrip trip = new FerryTrip();
        trip.setId(tripId);
        trip.setWayId(wayId);
        trip.setDriverId(driverId);
        trip.setStatus(TripStatus.IN_PROGRESS);
        trip.setStartedAt(Instant.now());

        LiveLocationResponse live = LiveLocationResponse.builder()
                .tripId(tripId)
                .wayId(wayId)
                .nextPointId(pointId)
                .nextPointEtaMinutes(6)
                .build();

        when(assignmentRepository.findByEmployeeId(empId)).thenReturn(List.of(assignment));
        when(wayRepository.findById(wayId)).thenReturn(Optional.of(way));
        when(pointRepository.findByWayIdOrderBySequenceOrderAsc(wayId)).thenReturn(List.of(point));
        when(assignmentRepository.findByWayId(wayId)).thenReturn(List.of(assignment));
        when(userContactClient.fetchContactsByIds(any())).thenReturn(Map.of(
                driverId, UserContactDto.builder().userId(driverId).fullName("Driver A").build(),
                empId, UserContactDto.builder().userId(empId).fullName("Alice").build()
        ));
        when(tripRepository.findFirstByWayIdAndStatusOrderByStartedAtDesc(wayId, TripStatus.IN_PROGRESS))
                .thenReturn(Optional.of(trip));
        when(liveLocationCacheService.getLocation(tripId)).thenReturn(Optional.of(live));

        EmployeeMyWayResponse response = wayManagementService.getEmployeeMyWay(empId);

        assertEquals("WAY-01", response.getWay().getCode());
        assertEquals("Pickup 1", response.getMyPoint().getName());
        assertNotNull(response.getActiveTrip());
        assertEquals(6, response.getLiveLocation().getNextPointEtaMinutes());
    }
}
