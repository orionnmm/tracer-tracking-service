package com.tracer.tracking_service.api;

import com.tracer.tracking_service.dto.AssignEmployeesRequest;
import com.tracer.tracking_service.dto.EmployeeMyWayResponse;
import com.tracer.tracking_service.dto.LiveLocationResponse;
import com.tracer.tracking_service.dto.LocationUpdatePayload;
import com.tracer.tracking_service.dto.StartTripRequest;
import com.tracer.tracking_service.dto.TripResponse;
import com.tracer.tracking_service.dto.WayPointRequest;
import com.tracer.tracking_service.dto.WayPointResponse;
import com.tracer.tracking_service.dto.WayRequest;
import com.tracer.tracking_service.dto.WayResponse;
import com.tracer.tracking_service.service.TripTrackingService;
import com.tracer.tracking_service.service.WayManagementService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/**
 * Unified REST API for Admin route/way management, live fleet visibility,
 * Driver trip lifecycle & GPS updates, and Employee route/ETA tracking.
 */
@RestController
@RequiredArgsConstructor
public class WayApi {

    private final WayManagementService wayManagementService;
    private final TripTrackingService tripTrackingService;

    @GetMapping("/admin/ways")
    public List<WayResponse> listWays(@RequestParam(defaultValue = "true") boolean hydrateContacts) {
        return wayManagementService.listAllWays(hydrateContacts);
    }

    @GetMapping("/admin/ways/{wayId}")
    public WayResponse getWay(
            @PathVariable UUID wayId,
            @RequestParam(defaultValue = "true") boolean hydrateContacts
    ) {
        return wayManagementService.getWay(wayId, hydrateContacts);
    }

    @PostMapping("/admin/ways")
    @ResponseStatus(HttpStatus.CREATED)
    public WayResponse createWay(@Valid @RequestBody WayRequest request) {
        return wayManagementService.createWay(request);
    }

    @PutMapping("/admin/ways/{wayId}")
    public WayResponse updateWay(
            @PathVariable UUID wayId,
            @Valid @RequestBody WayRequest request
    ) {
        return wayManagementService.updateWay(wayId, request);
    }

    @DeleteMapping("/admin/ways/{wayId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteWay(@PathVariable UUID wayId) {
        wayManagementService.deleteWay(wayId);
    }

    @PostMapping("/admin/ways/{wayId}/points")
    @ResponseStatus(HttpStatus.CREATED)
    public WayPointResponse addPoint(
            @PathVariable UUID wayId,
            @Valid @RequestBody WayPointRequest request
    ) {
        return wayManagementService.addPoint(wayId, request);
    }

    @PutMapping("/admin/ways/{wayId}/points/{pointId}")
    public WayPointResponse updatePoint(
            @PathVariable UUID wayId,
            @PathVariable UUID pointId,
            @Valid @RequestBody WayPointRequest request
    ) {
        return wayManagementService.updatePoint(wayId, pointId, request);
    }

    @DeleteMapping("/admin/ways/{wayId}/points/{pointId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deletePoint(
            @PathVariable UUID wayId,
            @PathVariable UUID pointId
    ) {
        wayManagementService.deletePoint(wayId, pointId);
    }

    @PostMapping("/admin/ways/{wayId}/points/{pointId}/employees")
    public WayPointResponse assignEmployees(
            @PathVariable UUID wayId,
            @PathVariable UUID pointId,
            @Valid @RequestBody AssignEmployeesRequest request
    ) {
        return wayManagementService.assignEmployeesToPoint(wayId, pointId, request.getEmployeeIds());
    }

    @DeleteMapping("/admin/ways/{wayId}/points/{pointId}/employees/{employeeId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeEmployee(
            @PathVariable UUID wayId,
            @PathVariable UUID pointId,
            @PathVariable UUID employeeId
    ) {
        wayManagementService.removeEmployeeFromPoint(wayId, pointId, employeeId);
    }

    @GetMapping("/admin/tracking/live")
    public List<LiveLocationResponse> getLiveFleetLocations() {
        return tripTrackingService.getLiveFleetLocations();
    }

    @GetMapping("/admin/trips/active")
    public List<TripResponse> getActiveTrips() {
        return tripTrackingService.getActiveTrips();
    }

    @GetMapping("/driver/ways")
    public List<WayResponse> getDriverWays(Authentication authentication) {
        return wayManagementService.getDriverActiveWays(extractUserId(authentication));
    }

    @PostMapping("/driver/trips/start")
    @ResponseStatus(HttpStatus.CREATED)
    public TripResponse startTrip(
            Authentication authentication,
            @Valid @RequestBody StartTripRequest request
    ) {
        UUID callerId = extractUserId(authentication);
        boolean isAdmin = hasRole(authentication, "ROLE_ADMIN");
        return tripTrackingService.startTrip(callerId, isAdmin, request.getWayId());
    }

    @PostMapping("/driver/trips/{tripId}/complete")
    public TripResponse completeTrip(
            @PathVariable UUID tripId,
            Authentication authentication
    ) {
        UUID callerId = extractUserId(authentication);
        boolean isAdmin = hasRole(authentication, "ROLE_ADMIN");
        return tripTrackingService.completeTrip(tripId, callerId, isAdmin);
    }

    @PostMapping("/driver/trips/{tripId}/location")
    public LiveLocationResponse updateLocation(
            @PathVariable UUID tripId,
            Authentication authentication,
            @Valid @RequestBody LocationUpdatePayload payload
    ) {
        return tripTrackingService.ingestLocation(tripId, payload, extractUserId(authentication));
    }

    @GetMapping("/employee/my-way")
    public EmployeeMyWayResponse getEmployeeMyWay(Authentication authentication) {
        return wayManagementService.getEmployeeMyWay(extractUserId(authentication));
    }

    private UUID extractUserId(Authentication authentication) {
        if (authentication != null && authentication.getPrincipal() instanceof Jwt jwt) {
            String rawUserId = jwt.getClaimAsString("user_id");
            if (rawUserId != null && !rawUserId.isBlank()) {
                try {
                    return UUID.fromString(rawUserId);
                } catch (IllegalArgumentException ignored) {
                    throw new AccessDeniedException("Token contains an invalid user_id claim");
                }
            }
        }
        throw new AccessDeniedException("Token does not contain a valid user_id claim");
    }

    private boolean hasRole(Authentication authentication, String role) {
        if (authentication == null) {
            return false;
        }
        return authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .anyMatch(role::equals);
    }
}
