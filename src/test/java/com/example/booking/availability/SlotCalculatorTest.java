package com.example.booking.availability;

import com.example.booking.availability.SlotCalculator.Busy;
import com.example.booking.availability.SlotCalculator.Slot;
import com.example.booking.availability.SlotCalculator.WorkingInterval;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SlotCalculatorTest {

    private static final ZoneId DOUALA = ZoneId.of("Africa/Douala"); // UTC+1, no DST
    private static final LocalDate WED = LocalDate.of(2026, 3, 11);  // a Wednesday
    private static final Instant NOW = Instant.parse("2026-03-10T08:00:00Z"); // the day before

    private final SlotCalculator calculator = new SlotCalculator(Clock.fixed(NOW, ZoneOffset.UTC));

    private static WorkingInterval hours(String from, String to) {
        return new WorkingInterval(DayOfWeek.WEDNESDAY, LocalTime.parse(from), LocalTime.parse(to));
    }

    /** Instant of a local time on WED in Africa/Douala. */
    private static Instant at(String time) {
        return WED.atTime(LocalTime.parse(time)).atZone(DOUALA).toInstant();
    }

    private static Busy busy(String from, String to) {
        return new Busy(at(from), at(to));
    }

    private List<Slot> compute(SlotCalculator calc, int duration, int buffer, int step,
                               List<WorkingInterval> intervals, boolean dayOff, List<Busy> bookings) {
        return calc.freeSlots(WED, DOUALA, duration, buffer, step, intervals, dayOff, bookings);
    }

    private List<Slot> compute(int duration, int buffer, int step, List<WorkingInterval> intervals, List<Busy> bookings) {
        return compute(calculator, duration, buffer, step, intervals, false, bookings);
    }

    private static List<String> starts(List<Slot> slots) {
        return slots.stream().map(s -> s.start().atZone(DOUALA).toLocalTime().toString()).toList();
    }

    @Test
    void slotsFollowTheStepAcrossWorkingHours() {
        List<Slot> slots = compute(60, 0, 60, List.of(hours("09:00", "12:00")), List.of());
        assertThat(starts(slots)).containsExactly("09:00", "10:00", "11:00");
    }

    @Test
    void smallerStepGivesOverlappingCandidates() {
        List<Slot> slots = compute(60, 0, 30, List.of(hours("09:00", "12:00")), List.of());
        assertThat(starts(slots)).containsExactly("09:00", "09:30", "10:00", "10:30", "11:00");
    }

    @Test
    void stepLargerThanDurationLeavesGaps() {
        List<Slot> slots = compute(30, 0, 90, List.of(hours("09:00", "12:00")), List.of());
        assertThat(starts(slots)).containsExactly("09:00", "10:30");
    }

    @Test
    void gridIsCountedFromTheStartOfTheInterval() {
        List<Slot> slots = compute(60, 0, 30, List.of(hours("09:10", "11:00")), List.of());
        assertThat(starts(slots)).containsExactly("09:10", "09:40");
    }

    @Test
    void slotEndEqualsStartPlusDuration() {
        List<Slot> slots = compute(45, 0, 45, List.of(hours("09:00", "10:30")), List.of());
        assertThat(slots).hasSize(2);
        assertThat(slots.get(0).end()).isEqualTo(slots.get(0).start().plusSeconds(45 * 60));
        assertThat(slots.get(1).start()).isEqualTo(at("09:45"));
        assertThat(slots.get(1).end()).isEqualTo(at("10:30"));
    }

    @Test
    void appointmentMustFitBeforeClosing() {
        List<Slot> slots = compute(90, 0, 30, List.of(hours("09:00", "11:00")), List.of());
        assertThat(starts(slots)).containsExactly("09:00", "09:30");
    }

    @Test
    void serviceLongerThanTheIntervalGivesNoSlot() {
        assertThat(compute(120, 0, 30, List.of(hours("09:00", "10:00")), List.of())).isEmpty();
    }

    @Test
    void slotEndingExactlyAtClosingIsAllowed() {
        List<Slot> slots = compute(60, 0, 60, List.of(hours("09:00", "10:00")), List.of());
        assertThat(starts(slots)).containsExactly("09:00");
    }

    @Test
    void slotOneMinuteTooLongIsRejected() {
        assertThat(compute(60, 0, 60, List.of(hours("09:00", "09:59")), List.of())).isEmpty();
    }

    @Test
    void bufferKeepsDistanceOnBothSidesOfABooking() {
        List<Slot> slots = compute(60, 15, 30, List.of(hours("09:00", "14:00")),
                List.of(busy("10:00", "11:00")));
        assertThat(starts(slots)).containsExactly("11:30", "12:00", "12:30", "13:00");
    }

    @Test
    void slotTouchingTheBufferBoundaryIsAllowed() {
        List<Slot> slots = compute(30, 15, 15, List.of(hours("10:00", "13:00")),
                List.of(busy("10:00", "11:00")));
        assertThat(starts(slots)).containsExactly("11:15", "11:30", "11:45", "12:00", "12:15", "12:30");
    }

    @Test
    void adjacentBookingsAreAllowedWithoutBuffer() {
        List<Slot> slots = compute(60, 0, 60, List.of(hours("09:00", "12:00")),
                List.of(busy("10:00", "11:00")));
        assertThat(starts(slots)).containsExactly("09:00", "11:00");
    }

    @Test
    void anOverlappingBookingBlocksEveryCandidateItTouches() {
        List<Slot> slots = compute(60, 0, 30, List.of(hours("09:00", "12:00")),
                List.of(busy("09:45", "10:15")));
        assertThat(starts(slots)).containsExactly("10:30", "11:00");
    }

    @Test
    void severalBookingsAreAllRespected() {
        List<Slot> slots = compute(60, 0, 60, List.of(hours("09:00", "14:00")),
                List.of(busy("09:00", "10:00"), busy("11:00", "12:00")));
        assertThat(starts(slots)).containsExactly("10:00", "12:00", "13:00");
    }

    @Test
    void aBookingOnAnotherDayIsIgnored() {
        Instant nextDay = at("09:00").plusSeconds(86400);
        List<Slot> slots = compute(60, 0, 60, List.of(hours("09:00", "10:00")),
                List.of(new Busy(nextDay, nextDay.plusSeconds(3600))));
        assertThat(starts(slots)).containsExactly("09:00");
    }

    @Test
    void dayOffGivesNoSlots() {
        List<Slot> slots = compute(calculator, 60, 0, 60, List.of(hours("09:00", "17:00")), true, List.of());
        assertThat(slots).isEmpty();
    }

    @Test
    void emptyWorkingHoursGiveNoSlots() {
        assertThat(compute(60, 0, 60, List.of(), List.of())).isEmpty();
    }

    @Test
    void onlyIntervalsOfTheRequestedWeekdayCount() {
        WorkingInterval thursday = new WorkingInterval(DayOfWeek.THURSDAY, LocalTime.of(9, 0), LocalTime.of(12, 0));
        assertThat(compute(60, 0, 60, List.of(thursday), List.of())).isEmpty();
    }

    @Test
    void severalIntervalsOnOneDayAreReturnedInTimeOrder() {
        List<Slot> slots = compute(60, 0, 60,
                List.of(hours("14:00", "15:00"), hours("09:00", "10:00")), List.of());
        assertThat(starts(slots)).containsExactly("09:00", "14:00");
    }

    @Test
    void slotsInThePastAreDropped() {
        // 10:15 local time on the day itself
        SlotCalculator midMorning = new SlotCalculator(Clock.fixed(at("10:15"), ZoneOffset.UTC));
        List<Slot> slots = compute(midMorning, 60, 0, 30, List.of(hours("09:00", "12:00")), false, List.of());
        assertThat(starts(slots)).containsExactly("10:30", "11:00");
    }

    @Test
    void aSlotStartingExactlyNowIsDropped() {
        SlotCalculator atTen = new SlotCalculator(Clock.fixed(at("10:00"), ZoneOffset.UTC));
        List<Slot> slots = compute(atTen, 60, 0, 60, List.of(hours("09:00", "12:00")), false, List.of());
        assertThat(starts(slots)).containsExactly("11:00");
    }

    @Test
    void aDayInThePastHasNoSlots() {
        SlotCalculator later = new SlotCalculator(Clock.fixed(Instant.parse("2026-03-12T00:00:00Z"), ZoneOffset.UTC));
        assertThat(compute(later, 60, 0, 60, List.of(hours("09:00", "17:00")), false, List.of())).isEmpty();
    }

    @Test
    void workingHoursAreInterpretedInTheBusinessZone() {
        List<WorkingInterval> nine = List.of(hours("09:00", "10:00"));
        List<Slot> douala = calculator.freeSlots(WED, DOUALA, 60, 0, 60, nine, false, List.of());
        List<Slot> utc = calculator.freeSlots(WED, ZoneOffset.UTC, 60, 0, 60, nine, false, List.of());
        assertThat(douala.get(0).start()).isEqualTo(Instant.parse("2026-03-11T08:00:00Z"));
        assertThat(utc.get(0).start()).isEqualTo(Instant.parse("2026-03-11T09:00:00Z"));
    }

    @Test
    void zonesWithDaylightSavingUseTheirCurrentOffset() {
        // New York is on summer time (UTC-4) since 8 March 2026
        List<Slot> slots = calculator.freeSlots(WED, ZoneId.of("America/New_York"), 60, 0, 60,
                List.of(hours("09:00", "10:00")), false, List.of());
        assertThat(slots.get(0).start()).isEqualTo(Instant.parse("2026-03-11T13:00:00Z"));
    }

    @Test
    void rejectsInvalidParameters() {
        List<WorkingInterval> h = List.of(hours("09:00", "10:00"));
        assertThatThrownBy(() -> compute(0, 0, 30, h, List.of())).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> compute(60, 0, 0, h, List.of())).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> compute(60, -1, 30, h, List.of())).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void conflictsDetectsOverlapAndRespectsBufferEdges() {
        Busy existing = new Busy(at("10:00"), at("11:00"));
        assertThat(SlotCalculator.conflicts(at("10:30"), at("11:30"), 0, existing)).isTrue();
        assertThat(SlotCalculator.conflicts(at("11:00"), at("12:00"), 0, existing)).isFalse();
        assertThat(SlotCalculator.conflicts(at("09:00"), at("10:00"), 0, existing)).isFalse();
        assertThat(SlotCalculator.conflicts(at("11:00"), at("12:00"), 15, existing)).isTrue();
        assertThat(SlotCalculator.conflicts(at("11:15"), at("12:15"), 15, existing)).isFalse();
        assertThat(SlotCalculator.conflicts(at("08:45"), at("09:45"), 15, existing)).isFalse();
        assertThat(SlotCalculator.conflicts(at("08:45"), at("09:46"), 15, existing)).isTrue();
    }
}
