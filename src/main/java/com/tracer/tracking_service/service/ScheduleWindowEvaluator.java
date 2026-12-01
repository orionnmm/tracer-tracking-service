package com.tracer.tracking_service.service;

import com.tracer.tracking_service.entity.FerryWay;

import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;

/**
 * Evaluates whether live GPS location sharing is currently permitted based on a {@link FerryWay}'s
 * configured pickup and drop-off time windows.
 */
public final class ScheduleWindowEvaluator {

    private ScheduleWindowEvaluator() {
    }

    public static String resolveActiveWindow(FerryWay way, Instant now) {
        boolean hasPickup = isConfigured(way.getPickupStartTime(), way.getPickupEndTime());
        boolean hasDropoff = isConfigured(way.getDropoffStartTime(), way.getDropoffEndTime());

        if (!hasPickup && !hasDropoff) {
            return "ALWAYS_ON";
        }

        ZoneId zoneId = resolveZone(way.getScheduleTimezone());
        LocalTime localTime = ZonedDateTime.ofInstant(now, zoneId).toLocalTime();

        if (hasPickup && isWithinRange(localTime, way.getPickupStartTime(), way.getPickupEndTime())) {
            return "PICKUP";
        }
        if (hasDropoff && isWithinRange(localTime, way.getDropoffStartTime(), way.getDropoffEndTime())) {
            return "DROPOFF";
        }
        return "OFF";
    }

    public static boolean isLocationSharingActive(FerryWay way, Instant now) {
        return !"OFF".equals(resolveActiveWindow(way, now));
    }

    public static void validateScheduleConfig(
            String pickupStart,
            String pickupEnd,
            String dropoffStart,
            String dropoffEnd,
            String timezone
    ) {
        if ((pickupStart != null) != (pickupEnd != null)) {
            throw new IllegalArgumentException("pickupStartTime and pickupEndTime must both be provided together");
        }
        if ((dropoffStart != null) != (dropoffEnd != null)) {
            throw new IllegalArgumentException("dropoffStartTime and dropoffEndTime must both be provided together");
        }
        if (timezone != null && !timezone.isBlank()) {
            ZoneId.of(timezone.trim());
        }
    }

    private static boolean isConfigured(String start, String end) {
        return start != null && !start.isBlank() && end != null && !end.isBlank();
    }

    private static ZoneId resolveZone(String timezone) {
        if (timezone == null || timezone.isBlank()) {
            return ZoneId.of("Asia/Yangon");
        }
        return ZoneId.of(timezone.trim());
    }

    private static boolean isWithinRange(LocalTime current, String startStr, String endStr) {
        LocalTime start = LocalTime.parse(startStr);
        LocalTime end = LocalTime.parse(endStr);
        if (!end.isBefore(start)) {
            return !current.isBefore(start) && !current.isAfter(end);
        }
        return !current.isBefore(start) || !current.isAfter(end);
    }
}
