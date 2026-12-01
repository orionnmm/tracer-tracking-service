package com.tracer.tracking_service.service;

import com.tracer.tracking_service.entity.FerryWay;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.ZonedDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ScheduleWindowEvaluatorTest {

    @Test
    void returnsAlwaysOnWhenNoWindowsConfigured() {
        FerryWay way = new FerryWay();
        Instant now = Instant.parse("2026-12-01T01:00:00Z");

        assertEquals("ALWAYS_ON", ScheduleWindowEvaluator.resolveActiveWindow(way, now));
        assertTrue(ScheduleWindowEvaluator.isLocationSharingActive(way, now));
    }

    @Test
    void evaluatesPickupDropoffAndOffWindowsInConfiguredTimezone() {
        FerryWay way = new FerryWay();
        way.setPickupStartTime("07:00");
        way.setPickupEndTime("09:00");
        way.setDropoffStartTime("17:00");
        way.setDropoffEndTime("19:00");
        way.setScheduleTimezone("Asia/Yangon");

        Instant morningPickup = ZonedDateTime.parse("2026-12-01T07:30:00+06:30").toInstant();
        Instant middayOff = ZonedDateTime.parse("2026-12-01T12:00:00+06:30").toInstant();
        Instant eveningDropoff = ZonedDateTime.parse("2026-12-01T18:15:00+06:30").toInstant();

        assertEquals("PICKUP", ScheduleWindowEvaluator.resolveActiveWindow(way, morningPickup));
        assertTrue(ScheduleWindowEvaluator.isLocationSharingActive(way, morningPickup));

        assertEquals("OFF", ScheduleWindowEvaluator.resolveActiveWindow(way, middayOff));
        assertFalse(ScheduleWindowEvaluator.isLocationSharingActive(way, middayOff));

        assertEquals("DROPOFF", ScheduleWindowEvaluator.resolveActiveWindow(way, eveningDropoff));
        assertTrue(ScheduleWindowEvaluator.isLocationSharingActive(way, eveningDropoff));
    }

    @Test
    void supportsOvernightWindowRange() {
        FerryWay way = new FerryWay();
        way.setPickupStartTime("22:00");
        way.setPickupEndTime("02:00");
        way.setScheduleTimezone("UTC");

        Instant nightTime = Instant.parse("2026-12-01T23:30:00Z");
        Instant earlyMorning = Instant.parse("2026-12-02T01:30:00Z");
        Instant daytime = Instant.parse("2026-12-02T10:00:00Z");

        assertEquals("PICKUP", ScheduleWindowEvaluator.resolveActiveWindow(way, nightTime));
        assertEquals("PICKUP", ScheduleWindowEvaluator.resolveActiveWindow(way, earlyMorning));
        assertEquals("OFF", ScheduleWindowEvaluator.resolveActiveWindow(way, daytime));
    }

    @Test
    void rejectsIncompleteWindowPairsOrInvalidTimezone() {
        assertThrows(IllegalArgumentException.class, () ->
                ScheduleWindowEvaluator.validateScheduleConfig("07:00", null, null, null, "Asia/Yangon"));

        assertThrows(IllegalArgumentException.class, () ->
                ScheduleWindowEvaluator.validateScheduleConfig(null, null, "17:00", null, "Asia/Yangon"));

        assertThrows(Exception.class, () ->
                ScheduleWindowEvaluator.validateScheduleConfig("07:00", "09:00", null, null, "Invalid/Zone"));
    }
}
