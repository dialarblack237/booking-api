package com.example.booking.reminder;

import com.example.booking.domain.Booking;
import com.example.booking.domain.Provider;
import com.example.booking.domain.Role;
import com.example.booking.domain.ServiceOffering;
import com.example.booking.domain.User;
import com.example.booking.repository.BookingRepository;
import com.example.booking.support.IntegrationTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;

import java.time.Duration;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

/** Exercises the real repository query behind the reminder job (H2 in PostgreSQL mode). */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ReminderIT extends IntegrationTestBase {

    @Autowired ReminderService reminders;
    @Autowired BookingRepository repo;

    private User customer;
    private Provider provider;
    private ServiceOffering service;

    @BeforeEach
    void setUp() {
        customer = saveUser("customer@example.com", Role.CUSTOMER);
        User staff = saveUser("staff@example.com", Role.STAFF);
        provider = saveProvider(staff, "Dr Staff", 0);
        service = saveService("Consultation", 30);
    }

    private Booking confirmedAt(Instant start) {
        Booking b = saveBooking(customer, provider, service, start, 30);
        b.confirm();
        return bookingRepository.save(b);
    }

    private Instant reminderOf(Booking b) {
        return repo.findById(b.getId()).orElseThrow().getReminderSentAt();
    }

    @Test
    void confirmedBookingInsideTheWindow_getsMarked_andIsNotRemindedTwice() {
        Instant now = Instant.now();
        Booking inside = confirmedAt(now.plus(Duration.ofHours(10)));

        int first = reminders.sendDueReminders(now);
        assertThat(first).isEqualTo(1);
        assertThat(reminderOf(inside)).isNotNull();

        Instant firstMark = reminderOf(inside);
        int second = reminders.sendDueReminders(now.plusSeconds(60));
        assertThat(second).isZero();
        assertThat(reminderOf(inside)).isEqualTo(firstMark);
    }

    @Test
    void confirmedBookingOutsideTheWindow_isLeftAlone() {
        Instant now = Instant.now();
        Booking farAway = confirmedAt(now.plus(Duration.ofHours(60)));

        assertThat(reminders.sendDueReminders(now)).isZero();
        assertThat(reminderOf(farAway)).isNull();
    }

    @Test
    void pendingAndCancelledBookingsInsideTheWindow_areNotReminded() {
        Instant now = Instant.now();
        Booking pending = saveBooking(customer, provider, service, now.plus(Duration.ofHours(5)), 30);
        Booking cancelled = saveBooking(customer, provider, service, now.plus(Duration.ofHours(7)), 30);
        cancelled.cancel();
        bookingRepository.save(cancelled);

        assertThat(reminders.sendDueReminders(now)).isZero();
        assertThat(reminderOf(pending)).isNull();
        assertThat(reminderOf(cancelled)).isNull();
    }

    @Test
    void bookingsAlreadyStarted_areNotReminded() {
        Instant now = Instant.now();
        Booking started = confirmedAt(now.minus(Duration.ofHours(1)));

        assertThat(reminders.sendDueReminders(now)).isZero();
        assertThat(reminderOf(started)).isNull();
    }

    @Test
    void onlyTheBookingsInsideTheWindowAreMarked_whenThereAreSeveral() {
        Instant now = Instant.now();
        Booking soon = confirmedAt(now.plus(Duration.ofHours(2)));
        Booking later = confirmedAt(now.plus(Duration.ofHours(20)));
        Booking tooFar = confirmedAt(now.plus(Duration.ofHours(72)));

        assertThat(reminders.sendDueReminders(now)).isEqualTo(2);
        assertThat(reminderOf(soon)).isNotNull();
        assertThat(reminderOf(later)).isNotNull();
        assertThat(reminderOf(tooFar)).isNull();
    }

    @Test
    void aBookingMovingIntoTheWindowLater_isPickedUpByALaterRun() {
        Instant now = Instant.now();
        Booking b = confirmedAt(now.plus(Duration.ofHours(40)));

        assertThat(reminders.sendDueReminders(now)).isZero();
        // one day and a half later the start is inside the 24 hour window
        assertThat(reminders.sendDueReminders(now.plus(Duration.ofHours(30)))).isEqualTo(1);
        assertThat(reminderOf(b)).isNotNull();
    }
}
