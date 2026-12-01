package com.tracer.tracking_service.api;

import com.tracer.tracking_service.config.SecurityConfig;
import com.tracer.tracking_service.constant.TripStatus;
import com.tracer.tracking_service.dto.EmployeeMyWayResponse;
import com.tracer.tracking_service.dto.LiveLocationResponse;
import com.tracer.tracking_service.dto.TripResponse;
import com.tracer.tracking_service.dto.UserContactDto;
import com.tracer.tracking_service.dto.WayPointResponse;
import com.tracer.tracking_service.dto.WayResponse;
import com.tracer.tracking_service.exception.ConflictException;
import com.tracer.tracking_service.exception.ResourceNotFoundException;
import com.tracer.tracking_service.service.TripTrackingService;
import com.tracer.tracking_service.service.WayManagementService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = {WayApi.class, ApiExceptionHandler.class})
@Import(SecurityConfig.class)
class WayApiTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtAuthenticationConverter jwtAuthenticationConverter;

    @MockitoBean
    private WayManagementService wayManagementService;

    @MockitoBean
    private TripTrackingService tripTrackingService;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @Test
    void rejectsUnauthenticatedRequests() throws Exception {
        mockMvc.perform(get("/admin/ways")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/driver/ways")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/employee/my-way")).andExpect(status().isUnauthorized());
    }

    @Test
    void enforcesRoleBasedAccessAcrossAdminDriverAndEmployeeEndpoints() throws Exception {
        UUID userId = UUID.randomUUID();

        mockMvc.perform(get("/admin/ways").with(jwtWithRoles(userId, "EMPLOYEE")))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/driver/ways").with(jwtWithRoles(userId, "EMPLOYEE")))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/admin/ways").with(jwtWithRoles(userId, "DRIVER")))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/admin/tracking/live").with(jwtWithRoles(userId, "DRIVER")))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminCanManageWaysPointsEmployeesAndViewLiveFleet() throws Exception {
        UUID adminId = UUID.randomUUID();
        UUID wayId = UUID.randomUUID();
        UUID pointId = UUID.randomUUID();
        UUID empId = UUID.randomUUID();
        UUID tripId = UUID.randomUUID();

        WayResponse way = WayResponse.builder()
                .id(wayId)
                .code("WAY-A1")
                .name("Downtown Ferry")
                .pickupStartTime("07:00")
                .pickupEndTime("09:00")
                .dropoffStartTime("17:00")
                .dropoffEndTime("19:00")
                .scheduleTimezone("Asia/Yangon")
                .active(true)
                .points(List.of())
                .build();

        WayPointResponse point = WayPointResponse.builder()
                .id(pointId)
                .wayId(wayId)
                .sequenceOrder(1)
                .name("Hledan Junction")
                .latitude(16.828)
                .longitude(96.131)
                .employeeCount(1)
                .employeeIds(List.of(empId))
                .employees(List.of(UserContactDto.builder()
                        .userId(empId)
                        .fullName("Alice")
                        .phone("+959111222")
                        .build()))
                .build();

        when(wayManagementService.createWay(any())).thenReturn(way);
        when(wayManagementService.listAllWays(true)).thenReturn(List.of(way));
        when(wayManagementService.addPoint(eq(wayId), any())).thenReturn(point);
        when(wayManagementService.assignEmployeesToPoint(wayId, pointId, List.of(empId))).thenReturn(point);
        when(tripTrackingService.getLiveFleetLocations()).thenReturn(List.of(
                LiveLocationResponse.builder()
                        .tripId(tripId)
                        .wayId(wayId)
                        .wayCode("WAY-A1")
                        .latitude(16.82)
                        .longitude(96.13)
                        .nextPointEtaMinutes(4)
                        .build()
        ));

        mockMvc.perform(post("/admin/ways")
                        .with(jwtWithRoles(adminId, "ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "code": "WAY-A1",
                                  "name": "Downtown Ferry",
                                  "pickupStartTime": "07:00",
                                  "pickupEndTime": "09:00",
                                  "dropoffStartTime": "17:00",
                                  "dropoffEndTime": "19:00",
                                  "scheduleTimezone": "Asia/Yangon"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value("WAY-A1"))
                .andExpect(jsonPath("$.pickupStartTime").value("07:00"));

        mockMvc.perform(get("/admin/ways").with(jwtWithRoles(adminId, "ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(wayId.toString()));

        mockMvc.perform(post("/admin/ways/{wayId}/points", wayId)
                        .with(jwtWithRoles(adminId, "ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "sequenceOrder": 1,
                                  "name": "Hledan Junction",
                                  "latitude": 16.828,
                                  "longitude": 96.131
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Hledan Junction"));

        mockMvc.perform(post("/admin/ways/{wayId}/points/{pointId}/employees", wayId, pointId)
                        .with(jwtWithRoles(adminId, "ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"employeeIds\":[\"" + empId + "\"]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.employees[0].fullName").value("Alice"));

        mockMvc.perform(get("/admin/tracking/live").with(jwtWithRoles(adminId, "ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].wayCode").value("WAY-A1"))
                .andExpect(jsonPath("$[0].nextPointEtaMinutes").value(4));

        mockMvc.perform(delete("/admin/ways/{wayId}", wayId).with(jwtWithRoles(adminId, "ADMIN")))
                .andExpect(status().isNoContent());
        verify(wayManagementService).deleteWay(wayId);
    }

    @Test
    void driverCanListWaysStartTripPublishLocationAndCompleteTrip() throws Exception {
        UUID driverId = UUID.randomUUID();
        UUID wayId = UUID.randomUUID();
        UUID tripId = UUID.randomUUID();

        when(wayManagementService.getDriverActiveWays(driverId)).thenReturn(List.of(
                WayResponse.builder().id(wayId).code("WAY-D1").name("Morning Route").points(List.of()).build()
        ));
        when(tripTrackingService.startTrip(driverId, false, wayId)).thenReturn(
                TripResponse.builder()
                        .id(tripId)
                        .wayId(wayId)
                        .wayName("Morning Route")
                        .driverId(driverId)
                        .status(TripStatus.IN_PROGRESS)
                        .build()
        );
        when(tripTrackingService.ingestLocation(eq(tripId), any(), eq(driverId))).thenReturn(
                LiveLocationResponse.builder()
                        .tripId(tripId)
                        .wayId(wayId)
                        .latitude(16.81)
                        .longitude(96.14)
                        .nextPointEtaMinutes(5)
                        .build()
        );
        when(tripTrackingService.completeTrip(tripId, driverId, false)).thenReturn(
                TripResponse.builder()
                        .id(tripId)
                        .wayId(wayId)
                        .driverId(driverId)
                        .status(TripStatus.COMPLETED)
                        .build()
        );

        mockMvc.perform(get("/driver/ways").with(jwtWithRoles(driverId, "DRIVER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].code").value("WAY-D1"));

        mockMvc.perform(post("/driver/trips/start")
                        .with(jwtWithRoles(driverId, "DRIVER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"wayId\":\"" + wayId + "\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("IN_PROGRESS"));

        mockMvc.perform(post("/driver/trips/{tripId}/location", tripId)
                        .with(jwtWithRoles(driverId, "DRIVER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"latitude\":16.81,\"longitude\":96.14,\"speedKmh\":32.0}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nextPointEtaMinutes").value(5));

        mockMvc.perform(post("/driver/trips/{tripId}/complete", tripId)
                        .with(jwtWithRoles(driverId, "DRIVER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"));
    }

    @Test
    void employeeCanFetchMyWay() throws Exception {
        UUID empId = UUID.randomUUID();
        UUID wayId = UUID.randomUUID();
        UUID pointId = UUID.randomUUID();

        EmployeeMyWayResponse response = EmployeeMyWayResponse.builder()
                .way(WayResponse.builder().id(wayId).code("WAY-E1").name("North Ferry").points(List.of()).build())
                .myPoint(WayPointResponse.builder().id(pointId).wayId(wayId).name("Stop 1").sequenceOrder(1).build())
                .liveLocation(LiveLocationResponse.builder().wayId(wayId).nextPointEtaMinutes(7).build())
                .build();

        when(wayManagementService.getEmployeeMyWay(empId)).thenReturn(response);

        mockMvc.perform(get("/employee/my-way").with(jwtWithRoles(empId, "EMPLOYEE")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.way.code").value("WAY-E1"))
                .andExpect(jsonPath("$.myPoint.name").value("Stop 1"))
                .andExpect(jsonPath("$.liveLocation.nextPointEtaMinutes").value(7));
    }

    @Test
    void returnsProblemDetailsForValidationConflictAndNotFoundErrors() throws Exception {
        UUID adminId = UUID.randomUUID();
        UUID driverId = UUID.randomUUID();
        UUID missingWayId = UUID.randomUUID();
        UUID tripId = UUID.randomUUID();

        mockMvc.perform(post("/admin/ways")
                        .with(jwtWithRoles(adminId, "ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"\",\"name\":\"Test\",\"pickupStartTime\":\"25:99\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").value("Validation Error"))
                .andExpect(jsonPath("$.errors.code").exists())
                .andExpect(jsonPath("$.errors.pickupStartTime").exists());

        when(wayManagementService.updateWay(eq(missingWayId), any()))
                .thenThrow(new ResourceNotFoundException("Way not found: " + missingWayId));

        mockMvc.perform(put("/admin/ways/{wayId}", missingWayId)
                        .with(jwtWithRoles(adminId, "ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"W1\",\"name\":\"Way 1\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.title").value("Resource Not Found"));

        when(tripTrackingService.ingestLocation(eq(tripId), any(), eq(driverId)))
                .thenThrow(new ConflictException("Location sharing is currently OFF outside pickup/drop-off time windows"));

        mockMvc.perform(post("/driver/trips/{tripId}/location", tripId)
                        .with(jwtWithRoles(driverId, "DRIVER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"latitude\":16.8,\"longitude\":96.1}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.title").value("Conflict"));
    }

    private RequestPostProcessor jwtWithRoles(UUID userId, String... roles) {
        Jwt token = Jwt.withTokenValue("test-token")
                .header("alg", "RS256")
                .subject("user-" + userId)
                .claim("user_id", userId.toString())
                .claim("roles", List.of(roles))
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(300))
                .build();
        return jwt().jwt(token)
                .authorities(jwtAuthenticationConverter.convert(token).getAuthorities());
    }
}
