package com.example.booking.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.ZoneId;

/**
 * Business rules, bound from app.booking.* (defaults live in application.yaml and are repeated
 * here so a missing value never produces a zero).
 *
 * @param zone                    business time zone: working hours and "a day" are interpreted in it
 * @param cancellationWindowHours customers cannot cancel less than this many hours before the start
 * @param maxActivePerCustomer    PENDING or CONFIRMED bookings (not yet finished) a customer may hold
 * @param slotStepMinutes         distance between two proposed start times
 * @param maxAdvanceDays          how far ahead a booking may be made
 */
@ConfigurationProperties(prefix = "app.booking")
public record BookingProperties(
        String zone,
        int cancellationWindowHours,
        int maxActivePerCustomer,
        int slotStepMinutes,
        int maxAdvanceDays
) {
    public BookingProperties {
        if (zone == null || zone.isBlank()) {
            zone = "Africa/Douala";
        }
        ZoneId.of(zone); // fail fast on a bad zone name
        if (cancellationWindowHours < 0) {
            cancellationWindowHours = 2;
        }
        if (maxActivePerCustomer <= 0) {
            maxActivePerCustomer = 3;
        }
        if (slotStepMinutes <= 0) {
            slotStepMinutes = 30;
        }
        if (maxAdvanceDays <= 0) {
            maxAdvanceDays = 90;
        }
    }

    public ZoneId zoneId() {
        return ZoneId.of(zone);
    }
}
