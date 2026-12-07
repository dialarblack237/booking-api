package com.example.booking.domain;

import com.example.booking.support.TestData;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class BookingTest {

    private static final Instant START = Instant.parse("2026-03-11T10:00:00Z");

    private Booking booking;

    @BeforeEach
    void setUp() {
        User customer = TestData.user(5L, "c@example.com", Role.CUSTOMER);
        User staff = TestData.user(20L, "s@example.com", Role.STAFF);
        Provider provider = TestData.provider(10L, staff, "Dr Test", 10);
        ServiceOffering service = TestData.service(1L, "Consultation", 60);
        booking = TestData.booking(100L, customer, provider, service, START, 60);
    }

    private Object activeStart() {
        return ReflectionTestUtils.getField(booking, "activeStart");
    }

    @Test
    void newBookingIsPendingAndActive() {
        assertThat(booking.getStatus()).isEqualTo(BookingStatus.PENDING);
        assertThat(booking.isActive()).isTrue();
        assertThat(booking.getStartTime()).isEqualTo(START);
        assertThat(booking.getEndTime()).isEqualTo(START.plusSeconds(3600));
        assertThat(booking.getReminderSentAt()).isNull();
        assertThat(activeStart()).isEqualTo(START);
    }

    @Test
    void confirmMovesPendingToConfirmedAndStaysActive() {
        booking.confirm();
        assertThat(booking.getStatus()).isEqualTo(BookingStatus.CONFIRMED);
        assertThat(booking.isActive()).isTrue();
        assertThat(activeStart()).isEqualTo(START);
    }

    @Test
    void cancelFromPendingReleasesTheActiveStart() {
        booking.cancel();
        assertThat(booking.getStatus()).isEqualTo(BookingStatus.CANCELLED);
        assertThat(booking.isActive()).isFalse();
        assertThat(activeStart()).isNull();
    }

    @Test
    void cancelFromConfirmedIsAllowed() {
        booking.confirm();
        booking.cancel();
        assertThat(booking.getStatus()).isEqualTo(BookingStatus.CANCELLED);
        assertThat(activeStart()).isNull();
    }

    @Test
    void completeNeedsAConfirmedBooking() {
        assertThatThrownBy(() -> booking.complete())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("PENDING")
                .hasMessageContaining("COMPLETED");
        booking.confirm();
        booking.complete();
        assertThat(booking.getStatus()).isEqualTo(BookingStatus.COMPLETED);
        assertThat(booking.isActive()).isFalse();
        assertThat(activeStart()).isNull();
    }

    @Test
    void noShowNeedsAConfirmedBooking() {
        assertThatThrownBy(() -> booking.markNoShow()).isInstanceOf(IllegalStateException.class);
        booking.confirm();
        booking.markNoShow();
        assertThat(booking.getStatus()).isEqualTo(BookingStatus.NO_SHOW);
        assertThat(booking.isActive()).isFalse();
        assertThat(activeStart()).isNull();
    }

    @Test
    void confirmingTwiceIsRejected() {
        booking.confirm();
        assertThatThrownBy(() -> booking.confirm())
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("cannot change a booking from CONFIRMED to CONFIRMED");
        assertThat(booking.getStatus()).isEqualTo(BookingStatus.CONFIRMED);
    }

    @Test
    void cancelledBookingCannotBeRevived() {
        booking.cancel();
        assertThatThrownBy(() -> booking.confirm()).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> booking.cancel()).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> booking.complete()).isInstanceOf(IllegalStateException.class);
        assertThat(booking.getStatus()).isEqualTo(BookingStatus.CANCELLED);
    }

    @Test
    void completedBookingIsFinal() {
        booking.confirm();
        booking.complete();
        assertThatThrownBy(() -> booking.cancel()).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> booking.markNoShow()).isInstanceOf(IllegalStateException.class);
        assertThat(booking.getStatus()).isEqualTo(BookingStatus.COMPLETED);
    }

    @Test
    void failedTransitionKeepsTheActiveStart() {
        assertThatThrownBy(() -> booking.complete()).isInstanceOf(IllegalStateException.class);
        assertThat(booking.getStatus()).isEqualTo(BookingStatus.PENDING);
        assertThat(activeStart()).isEqualTo(START);
    }

    @Test
    void markReminderSentRecordsTheTime() {
        Instant when = Instant.parse("2026-03-10T10:00:00Z");
        booking.markReminderSent(when);
        assertThat(booking.getReminderSentAt()).isEqualTo(when);
    }

    @Test
    void gettersExposeTheAssociations() {
        assertThat(booking.getId()).isEqualTo(100L);
        assertThat(booking.getCustomer().getId()).isEqualTo(5L);
        assertThat(booking.getProvider().getId()).isEqualTo(10L);
        assertThat(booking.getService().getId()).isEqualTo(1L);
    }
}
