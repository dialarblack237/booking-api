package com.example.booking.availability;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Pure availability computation: no database, no Spring. Everything it needs is passed in, and
 * "now" comes from the injected Clock so tests can freeze time.
 *
 * Rules:
 * - a slot starts on the grid of {@code stepMinutes} counted from the start of each working interval;
 * - the whole appointment must fit inside one working interval;
 * - a day off yields no slots;
 * - an existing booking occupies [start, end) and the provider needs {@code bufferMinutes} free on
 *   both sides of it, so two bookings are at least bufferMinutes apart;
 * - slots starting at or before "now" are dropped.
 */
public final class SlotCalculator {

    /** A working interval on one day of the week, in local time. */
    public record WorkingInterval(DayOfWeek day, LocalTime start, LocalTime end) {}

    /** An existing active booking. */
    public record Busy(Instant start, Instant end) {}

    /** A free appointment slot. */
    public record Slot(Instant start, Instant end) {}

    private final Clock clock;

    public SlotCalculator(Clock clock) {
        this.clock = clock;
    }

    public List<Slot> freeSlots(LocalDate date,
                                ZoneId zone,
                                int durationMinutes,
                                int bufferMinutes,
                                int stepMinutes,
                                List<WorkingInterval> workingHours,
                                boolean dayOff,
                                List<Busy> bookings) {
        if (durationMinutes <= 0) {
            throw new IllegalArgumentException("durationMinutes must be positive");
        }
        if (stepMinutes <= 0) {
            throw new IllegalArgumentException("stepMinutes must be positive");
        }
        if (bufferMinutes < 0) {
            throw new IllegalArgumentException("bufferMinutes must not be negative");
        }
        List<Slot> result = new ArrayList<>();
        if (dayOff) {
            return result;
        }
        Instant now = clock.instant();
        Duration duration = Duration.ofMinutes(durationMinutes);

        List<WorkingInterval> today = workingHours.stream()
                .filter(w -> w.day() == date.getDayOfWeek())
                .sorted(Comparator.comparing(WorkingInterval::start))
                .toList();

        for (WorkingInterval interval : today) {
            Instant intervalStart = date.atTime(interval.start()).atZone(zone).toInstant();
            Instant intervalEnd = date.atTime(interval.end()).atZone(zone).toInstant();
            Instant candidate = intervalStart;
            while (!candidate.plus(duration).isAfter(intervalEnd)) {
                Instant end = candidate.plus(duration);
                if (candidate.isAfter(now) && !conflictsWithAny(candidate, end, bufferMinutes, bookings)) {
                    result.add(new Slot(candidate, end));
                }
                candidate = candidate.plus(Duration.ofMinutes(stepMinutes));
            }
        }
        return result;
    }

    /** True when [start, end) comes closer than bufferMinutes to the existing booking. */
    public static boolean conflicts(Instant start, Instant end, int bufferMinutes, Busy booking) {
        Duration buffer = Duration.ofMinutes(bufferMinutes);
        return start.isBefore(booking.end().plus(buffer)) && booking.start().isBefore(end.plus(buffer));
    }

    private static boolean conflictsWithAny(Instant start, Instant end, int bufferMinutes, List<Busy> bookings) {
        for (Busy b : bookings) {
            if (conflicts(start, end, bufferMinutes, b)) {
                return true;
            }
        }
        return false;
    }
}
