package com.example.booking.reminder;

import com.example.booking.config.BookingProperties;
import com.example.booking.domain.Booking;
import com.example.booking.domain.BookingStatus;
import com.example.booking.domain.Provider;
import com.example.booking.domain.Role;
import com.example.booking.domain.ServiceOffering;
import com.example.booking.domain.User;
import com.example.booking.mail.MailDeliveryException;
import com.example.booking.mail.MailSender;
import com.example.booking.repository.BookingRepository;
import com.example.booking.support.TestData;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * The repository query itself (status, window, reminderSentAt IS NULL) is exercised against a real
 * database in the integration tests. Here the repository is replaced by an in-memory fake that
 * applies the same documented rule, so the service's use of it (arguments, marking, retries,
 * idempotency) can be verified without Spring.
 */
class ReminderServiceTest {

    private static final Instant NOW = Instant.parse("2026-03-10T10:00:00Z");
    private static final Duration WINDOW = Duration.ofHours(24);

    private BookingRepository repo;
    private MailSender mail;
    private ReminderService service;
    private final List<Booking> store = new ArrayList<>();

    private final User staff = TestData.user(20L, "staff@example.com", Role.STAFF);
    private final Provider provider = TestData.provider(10L, staff, "Dr Test", 0);
    private final ServiceOffering consultation = TestData.service(1L, "Consultation", 60);

    @BeforeEach
    void setUp() {
        repo = mock(BookingRepository.class);
        mail = mock(MailSender.class);
        BookingProperties bookingProps = new BookingProperties("Africa/Douala", 2, 3, 30, 90);
        service = new ReminderService(repo, mail, bookingProps, new ReminderProperties(true, 24, 60000));
        when(repo.findDueForReminder(any(BookingStatus.class), any(Instant.class), any(Instant.class)))
                .thenAnswer(inv -> {
                    BookingStatus status = inv.getArgument(0);
                    Instant now = inv.getArgument(1);
                    Instant until = inv.getArgument(2);
                    return store.stream()
                            .filter(b -> b.getStatus() == status)
                            .filter(b -> b.getReminderSentAt() == null)
                            .filter(b -> b.getStartTime().isAfter(now))
                            .filter(b -> !b.getStartTime().isAfter(until))
                            .sorted((a, c) -> a.getStartTime().compareTo(c.getStartTime()))
                            .toList();
                });
    }

    private Booking add(long id, String email, Instant start, boolean confirmed) {
        User c = TestData.user(100L + id, email, Role.CUSTOMER);
        Booking b = TestData.booking(id, c, provider, consultation, start, 60);
        if (confirmed) {
            b.confirm();
        }
        store.add(b);
        return b;
    }

    private Booking confirmedIn(long id, String email, Duration fromNow) {
        return add(id, email, NOW.plus(fromNow), true);
    }

    // ---- query arguments
    @Test
    void asksOnlyForConfirmedBookingsInTheWindowAfterNow() {
        service.sendDueReminders(NOW);

        verify(repo).findDueForReminder(BookingStatus.CONFIRMED, NOW, NOW.plus(WINDOW));
    }

    @Test
    void windowLengthComesFromTheProperties() {
        BookingProperties bp = new BookingProperties("Africa/Douala", 2, 3, 30, 90);
        ReminderService sixHours = new ReminderService(repo, mail, bp, new ReminderProperties(true, 6, 60000));

        sixHours.sendDueReminders(NOW);

        verify(repo).findDueForReminder(BookingStatus.CONFIRMED, NOW, NOW.plus(Duration.ofHours(6)));
    }

    @Test
    void noDueBookingsMeansNoMailAndZeroSent() {
        assertThat(service.sendDueReminders(NOW)).isZero();

        verify(mail, never()).send(anyString(), anyString(), anyString());
    }

    // ---- selection (through the fake)
    @Test
    void sendsOneReminderPerDueBooking() {
        confirmedIn(1, "a@example.com", Duration.ofHours(2));
        confirmedIn(2, "b@example.com", Duration.ofHours(10));

        assertThat(service.sendDueReminders(NOW)).isEqualTo(2);

        verify(mail, times(2)).send(anyString(), anyString(), anyString());
    }

    @Test
    void bookingStartingExactlyAtTheEndOfTheWindowIsReminded() {
        confirmedIn(1, "edge@example.com", WINDOW);

        assertThat(service.sendDueReminders(NOW)).isEqualTo(1);
    }

    @Test
    void bookingOneSecondBeyondTheWindowIsNotReminded() {
        confirmedIn(1, "late@example.com", WINDOW.plusSeconds(1));

        assertThat(service.sendDueReminders(NOW)).isZero();
        verify(mail, never()).send(anyString(), anyString(), anyString());
    }

    @Test
    void bookingStartingExactlyNowIsNotReminded() {
        confirmedIn(1, "now@example.com", Duration.ZERO);

        assertThat(service.sendDueReminders(NOW)).isZero();
    }

    @Test
    void bookingThatAlreadyStartedIsNotReminded() {
        confirmedIn(1, "past@example.com", Duration.ofMinutes(-30));

        assertThat(service.sendDueReminders(NOW)).isZero();
    }

    @Test
    void pendingBookingsAreNotReminded() {
        add(1, "pending@example.com", NOW.plus(Duration.ofHours(3)), false);

        assertThat(service.sendDueReminders(NOW)).isZero();
        verify(mail, never()).send(anyString(), anyString(), anyString());
    }

    @Test
    void cancelledBookingsAreNotReminded() {
        Booking b = confirmedIn(1, "cancelled@example.com", Duration.ofHours(3));
        b.cancel();

        assertThat(service.sendDueReminders(NOW)).isZero();
    }

    @Test
    void alreadyRemindedBookingsAreSkipped() {
        Booking b = confirmedIn(1, "done@example.com", Duration.ofHours(3));
        b.markReminderSent(NOW.minusSeconds(60));

        assertThat(service.sendDueReminders(NOW)).isZero();
        assertThat(b.getReminderSentAt()).isEqualTo(NOW.minusSeconds(60));
    }

    // ---- marking and idempotency
    @Test
    void sentBookingsAreMarkedWithTheRunTime() {
        Booking b = confirmedIn(1, "a@example.com", Duration.ofHours(3));

        service.sendDueReminders(NOW);

        assertThat(b.getReminderSentAt()).isEqualTo(NOW);
    }

    @Test
    void secondRunSendsNothing() {
        confirmedIn(1, "a@example.com", Duration.ofHours(3));
        confirmedIn(2, "b@example.com", Duration.ofHours(5));

        assertThat(service.sendDueReminders(NOW)).isEqualTo(2);
        assertThat(service.sendDueReminders(NOW.plusSeconds(60))).isZero();

        verify(mail, times(2)).send(anyString(), anyString(), anyString());
    }

    @Test
    void aLaterBookingEnteringTheWindowIsRemindedOnTheNextRun() {
        Booking early = confirmedIn(1, "a@example.com", Duration.ofHours(3));
        Booking later = confirmedIn(2, "b@example.com", Duration.ofHours(30));

        assertThat(service.sendDueReminders(NOW)).isEqualTo(1);
        assertThat(later.getReminderSentAt()).isNull();

        Instant nextDay = NOW.plus(Duration.ofHours(10));
        assertThat(service.sendDueReminders(nextDay)).isEqualTo(1);
        assertThat(later.getReminderSentAt()).isEqualTo(nextDay);
        assertThat(early.getReminderSentAt()).isEqualTo(NOW);
    }

    // ---- failures
    @Test
    void oneFailingMailDoesNotStopTheOthers() {
        Booking first = confirmedIn(1, "bad@example.com", Duration.ofHours(1));
        Booking second = confirmedIn(2, "ok1@example.com", Duration.ofHours(2));
        Booking third = confirmedIn(3, "ok2@example.com", Duration.ofHours(3));
        doThrow(new MailDeliveryException("smtp down", new RuntimeException("boom")))
                .when(mail).send(eq("bad@example.com"), anyString(), anyString());

        int sent = service.sendDueReminders(NOW);

        assertThat(sent).isEqualTo(2);
        assertThat(first.getReminderSentAt()).isNull();
        assertThat(second.getReminderSentAt()).isEqualTo(NOW);
        assertThat(third.getReminderSentAt()).isEqualTo(NOW);
        verify(mail).send(eq("ok2@example.com"), anyString(), anyString());
    }

    @Test
    void aFailedBookingIsRetriedOnTheNextRunAndNoOneIsMailedTwice() {
        Booking failing = confirmedIn(1, "flaky@example.com", Duration.ofHours(1));
        Booking fine = confirmedIn(2, "fine@example.com", Duration.ofHours(2));
        doThrow(new MailDeliveryException("smtp down", new RuntimeException("boom")))
                .doNothing()
                .when(mail).send(eq("flaky@example.com"), anyString(), anyString());

        assertThat(service.sendDueReminders(NOW)).isEqualTo(1);
        assertThat(failing.getReminderSentAt()).isNull();

        assertThat(service.sendDueReminders(NOW.plusSeconds(60))).isEqualTo(1);
        assertThat(failing.getReminderSentAt()).isEqualTo(NOW.plusSeconds(60));
        assertThat(fine.getReminderSentAt()).isEqualTo(NOW);
        verify(mail, times(1)).send(eq("fine@example.com"), anyString(), anyString());
        verify(mail, times(2)).send(eq("flaky@example.com"), anyString(), anyString());
    }

    @Test
    void anUnexpectedRuntimeErrorFromTheSenderIsAlsoContained() {
        Booking b = confirmedIn(1, "a@example.com", Duration.ofHours(1));
        doThrow(new IllegalStateException("unexpected")).when(mail).send(anyString(), anyString(), anyString());

        assertThat(service.sendDueReminders(NOW)).isZero();
        assertThat(b.getReminderSentAt()).isNull();
    }

    @Test
    void recoversAfterTheMailServerComesBack() {
        Booking b = confirmedIn(1, "a@example.com", Duration.ofHours(1));
        doThrow(new MailDeliveryException("down", new RuntimeException("x")))
                .doNothing()
                .when(mail).send(anyString(), anyString(), anyString());

        service.sendDueReminders(NOW);
        service.sendDueReminders(NOW.plusSeconds(120));

        assertThat(b.getReminderSentAt()).isEqualTo(NOW.plusSeconds(120));
    }

    // ---- content
    @Test
    void mailGoesToTheCustomerWithServiceInTheSubject() {
        confirmedIn(1, "who@example.com", Duration.ofHours(3));
        ArgumentCaptor<String> to = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> subject = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> body = ArgumentCaptor.forClass(String.class);

        service.sendDueReminders(NOW);

        verify(mail).send(to.capture(), subject.capture(), body.capture());
        assertThat(to.getValue()).isEqualTo("who@example.com");
        assertThat(subject.getValue()).isEqualTo("Reminder: your appointment for Consultation");
    }

    @Test
    void bodyShowsLocalTimeProviderAndCancellationRule() {
        // 2026-03-11T10:00Z is 11:00 in Africa/Douala (UTC+1), a Wednesday
        add(1, "who@example.com", Instant.parse("2026-03-11T10:00:00Z"), true);
        ArgumentCaptor<String> body = ArgumentCaptor.forClass(String.class);

        service.sendDueReminders(NOW);

        verify(mail).send(eq("who@example.com"), anyString(), body.capture());
        assertThat(body.getValue())
                .contains("Hello Test User")
                .contains("Service:  Consultation")
                .contains("With:     Dr Test")
                .contains("Wednesday 11 March 2026 at 11:00 (Africa/Douala)")
                .contains("cancel at least 2 hours before the start");
    }
}
