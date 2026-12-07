package com.example.booking.service;

import com.example.booking.config.BookingProperties;
import com.example.booking.domain.Booking;
import com.example.booking.domain.BookingStatus;
import com.example.booking.domain.Provider;
import com.example.booking.domain.Role;
import com.example.booking.domain.ServiceOffering;
import com.example.booking.domain.User;
import com.example.booking.dto.BookingDtos.BookingResponse;
import com.example.booking.dto.BookingDtos.CreateBookingRequest;
import com.example.booking.dto.PageResponse;
import com.example.booking.exception.BadRequestException;
import com.example.booking.exception.ConflictException;
import com.example.booking.exception.ForbiddenException;
import com.example.booking.exception.ResourceNotFoundException;
import com.example.booking.repository.BookingRepository;
import com.example.booking.repository.ProviderRepository;
import com.example.booking.repository.ServiceOfferingRepository;
import com.example.booking.support.TestData;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Time model: "now" is Tuesday 2026-03-10 09:00 local (08:00Z); the provider works on Wednesday
 * 09:00-17:00 Africa/Douala (UTC+1), so START (10:00Z = 11:00 local) is on the 30 minute grid.
 */
class BookingServiceTest {

    private static final Instant NOW = Instant.parse("2026-03-10T08:00:00Z");
    private static final Instant START = Instant.parse("2026-03-11T10:00:00Z");
    private static final Instant END = START.plus(Duration.ofMinutes(60));
    private static final LocalDate WED = LocalDate.of(2026, 3, 11);

    private BookingRepository bookings;
    private ProviderRepository providers;
    private ServiceOfferingRepository services;
    private BookingProperties props;
    private BookingService service;

    private final User customer = TestData.user(5L, "customer@example.com", Role.CUSTOMER);
    private final User otherCustomer = TestData.user(6L, "other@example.com", Role.CUSTOMER);
    private final User staff = TestData.user(20L, "staff@example.com", Role.STAFF);
    private final User admin = TestData.user(30L, "admin@example.com", Role.ADMIN);

    private Provider provider;
    private ServiceOffering consultation;

    @BeforeEach
    void setUp() {
        bookings = mock(BookingRepository.class);
        providers = mock(ProviderRepository.class);
        services = mock(ServiceOfferingRepository.class);
        props = new BookingProperties("Africa/Douala", 2, 3, 30, 90);

        provider = TestData.provider(10L, staff, "Dr Test", 15);
        provider.addWorkingHours(DayOfWeek.WEDNESDAY, LocalTime.of(9, 0), LocalTime.of(17, 0));
        consultation = TestData.service(1L, "Consultation", 60);

        when(services.findById(1L)).thenReturn(Optional.of(consultation));
        when(providers.findById(10L)).thenReturn(Optional.of(provider));
        when(bookings.saveAndFlush(any(Booking.class))).thenAnswer(inv -> inv.getArgument(0));

        service = build(NOW);
    }

    private BookingService build(Instant now) {
        Clock clock = Clock.fixed(now, ZoneOffset.UTC);
        AvailabilityService availability = new AvailabilityService(services, providers, bookings, props, clock);
        return new BookingService(bookings, providers, availability, props, clock);
    }

    private Booking existing(Long id, User owner, Instant start) {
        return TestData.booking(id, owner, provider, consultation, start, 60);
    }

    private Booking found(Long id, User owner) {
        Booking b = existing(id, owner, START);
        when(bookings.findWithDetails(id)).thenReturn(Optional.of(b));
        return b;
    }

    private Booking foundConfirmed(Long id, User owner) {
        Booking b = found(id, owner);
        b.confirm();
        return b;
    }

    private CreateBookingRequest request(Instant start) {
        return new CreateBookingRequest(1L, 10L, start);
    }

    // ---- create
    @Test
    void create_savesAPendingBookingWithTheServiceDuration() {
        BookingResponse r = service.create(request(START), customer);

        assertThat(r.status()).isEqualTo(BookingStatus.PENDING);
        assertThat(r.startTime()).isEqualTo(START);
        assertThat(r.endTime()).isEqualTo(END);
        assertThat(r.customerId()).isEqualTo(5L);
        assertThat(r.providerId()).isEqualTo(10L);
        assertThat(r.serviceId()).isEqualTo(1L);
        assertThat(r.serviceName()).isEqualTo("Consultation");
        assertThat(r.providerName()).isEqualTo("Dr Test");
        assertThat(r.reminderSentAt()).isNull();
        verify(bookings).saveAndFlush(any(Booking.class));
    }

    @Test
    void create_checksTheProviderCalendarIncludingTheBuffer() {
        service.create(request(START), customer);

        verify(bookings, times(1)).findProviderOverlapping(10L, BookingStatus.ACTIVE,
                START.minus(Duration.ofMinutes(15)), END.plus(Duration.ofMinutes(15)));
    }

    @Test
    void create_refusesWhenTheProviderIsBusy() {
        when(bookings.findProviderOverlapping(10L, BookingStatus.ACTIVE,
                START.minus(Duration.ofMinutes(15)), END.plus(Duration.ofMinutes(15))))
                .thenReturn(List.of(existing(50L, otherCustomer, START)));

        assertThatThrownBy(() -> service.create(request(START), customer))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("no longer available");
        verify(bookings, never()).saveAndFlush(any(Booking.class));
    }

    @Test
    void create_refusesWhenTheCustomerAlreadyHasABookingAtThatTime() {
        when(bookings.findCustomerOverlapping(5L, BookingStatus.ACTIVE, START, END))
                .thenReturn(List.of(existing(50L, customer, START)));

        assertThatThrownBy(() -> service.create(request(START), customer))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("already have a booking");
        verify(bookings, never()).saveAndFlush(any(Booking.class));
    }

    @Test
    void create_refusesWhenTheCustomerHoldsTheMaximumNumberOfBookings() {
        when(bookings.countByCustomerIdAndStatusInAndEndTimeAfter(5L, BookingStatus.ACTIVE, NOW)).thenReturn(3L);

        assertThatThrownBy(() -> service.create(request(START), customer))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("limit");
        verify(bookings, never()).saveAndFlush(any(Booking.class));
    }

    @Test
    void create_allowsTheLastBookingBelowTheLimit() {
        when(bookings.countByCustomerIdAndStatusInAndEndTimeAfter(5L, BookingStatus.ACTIVE, NOW)).thenReturn(2L);

        BookingResponse r = service.create(request(START), customer);

        assertThat(r.status()).isEqualTo(BookingStatus.PENDING);
    }

    @Test
    void create_unknownServiceIsNotFound() {
        when(services.findById(1L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.create(request(START), customer))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void create_unknownProviderIsNotFound() {
        when(providers.findById(10L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.create(request(START), customer))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void create_inactiveServiceIsRejected() {
        consultation.setActive(false);

        assertThatThrownBy(() -> service.create(request(START), customer))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("service is not available");
        verify(bookings, never()).saveAndFlush(any(Booking.class));
    }

    @Test
    void create_inactiveProviderIsRejected() {
        provider.setActive(false);

        assertThatThrownBy(() -> service.create(request(START), customer))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("provider is not available");
    }

    @Test
    void create_startInThePastIsRejected() {
        assertThatThrownBy(() -> service.create(request(NOW.minusSeconds(3600)), customer))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("future");
    }

    @Test
    void create_startExactlyNowIsRejected() {
        assertThatThrownBy(() -> service.create(request(NOW), customer))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("future");
    }

    @Test
    void create_beforeOpeningTimeIsRejected() {
        Instant sevenLocal = Instant.parse("2026-03-11T06:00:00Z");

        assertThatThrownBy(() -> service.create(request(sevenLocal), customer))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("not an available slot");
    }

    @Test
    void create_endingAfterClosingIsRejected() {
        Instant halfPastFourLocal = Instant.parse("2026-03-11T15:30:00Z"); // 16:30 local + 60 min > 17:00

        assertThatThrownBy(() -> service.create(request(halfPastFourLocal), customer))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("not an available slot");
    }

    @Test
    void create_lastSlotEndingExactlyAtClosingIsAccepted() {
        Instant fourLocal = Instant.parse("2026-03-11T15:00:00Z"); // 16:00-17:00 local

        BookingResponse r = service.create(request(fourLocal), customer);

        assertThat(r.endTime()).isEqualTo(Instant.parse("2026-03-11T16:00:00Z"));
    }

    @Test
    void create_offTheSlotGridIsRejected() {
        Instant offGrid = START.plusSeconds(10 * 60);

        assertThatThrownBy(() -> service.create(request(offGrid), customer))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("not an available slot");
    }

    @Test
    void create_onADayOffIsRejected() {
        provider.addDayOff(WED, "holiday");

        assertThatThrownBy(() -> service.create(request(START), customer))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("not an available slot");
    }

    @Test
    void create_onADayWithoutWorkingHoursIsRejected() {
        Instant thursday = START.plusSeconds(86400);

        assertThatThrownBy(() -> service.create(request(thursday), customer))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    void create_tooFarAheadIsRejected() {
        Instant farAway = NOW.plus(Duration.ofDays(120));

        assertThatThrownBy(() -> service.create(request(farAway), customer))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("days ahead");
    }

    // ---- cancel
    @Test
    void cancel_ownerCancelsAPendingBookingOutsideTheWindow() {
        found(100L, customer);

        BookingResponse r = service.cancel(100L, customer);

        assertThat(r.status()).isEqualTo(BookingStatus.CANCELLED);
    }

    @Test
    void cancel_ownerCancelsAConfirmedBooking() {
        foundConfirmed(100L, customer);

        assertThat(service.cancel(100L, customer).status()).isEqualTo(BookingStatus.CANCELLED);
    }

    @Test
    void cancel_exactlyAtTheWindowBoundaryIsAllowed() {
        found(100L, customer);
        BookingService atBoundary = build(START.minus(Duration.ofHours(2)));

        assertThat(atBoundary.cancel(100L, customer).status()).isEqualTo(BookingStatus.CANCELLED);
    }

    @Test
    void cancel_oneSecondInsideTheWindowIsRefused() {
        Booking b = found(100L, customer);
        BookingService tooLate = build(START.minus(Duration.ofHours(2)).plusSeconds(1));

        assertThatThrownBy(() -> tooLate.cancel(100L, customer))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("at least 2 hours");
        assertThat(b.getStatus()).isEqualTo(BookingStatus.PENDING);
    }

    @Test
    void cancel_staffCanCancelInsideTheWindow() {
        found(100L, customer);
        BookingService lastMinute = build(START.minusSeconds(60));

        assertThat(lastMinute.cancel(100L, staff).status()).isEqualTo(BookingStatus.CANCELLED);
    }

    @Test
    void cancel_adminCanCancelAnyBooking() {
        found(100L, customer);

        assertThat(service.cancel(100L, admin).status()).isEqualTo(BookingStatus.CANCELLED);
    }

    @Test
    void cancel_anotherCustomerSeesNotFound() {
        Booking b = found(100L, customer);

        assertThatThrownBy(() -> service.cancel(100L, otherCustomer))
                .isInstanceOf(ResourceNotFoundException.class);
        assertThat(b.getStatus()).isEqualTo(BookingStatus.PENDING);
    }

    @Test
    void cancel_unknownBookingIsNotFound() {
        assertThatThrownBy(() -> service.cancel(999L, customer))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void cancel_alreadyCancelledIsAConflict() {
        Booking b = found(100L, customer);
        b.cancel();

        assertThatThrownBy(() -> service.cancel(100L, customer))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("CANCELLED");
    }

    @Test
    void cancel_completedBookingCannotBeCancelled() {
        Booking b = foundConfirmed(100L, customer);
        b.complete();

        assertThatThrownBy(() -> service.cancel(100L, staff)).isInstanceOf(ConflictException.class);
    }

    // ---- confirm
    @Test
    void confirm_staffConfirmsAPendingBooking() {
        found(100L, customer);

        assertThat(service.confirm(100L, staff).status()).isEqualTo(BookingStatus.CONFIRMED);
    }

    @Test
    void confirm_adminMayConfirm() {
        found(100L, customer);

        assertThat(service.confirm(100L, admin).status()).isEqualTo(BookingStatus.CONFIRMED);
    }

    @Test
    void confirm_customerIsForbiddenEvenForTheirOwnBooking() {
        Booking b = found(100L, customer);

        assertThatThrownBy(() -> service.confirm(100L, customer)).isInstanceOf(ForbiddenException.class);
        assertThat(b.getStatus()).isEqualTo(BookingStatus.PENDING);
    }

    @Test
    void confirm_alreadyConfirmedIsAConflict() {
        foundConfirmed(100L, customer);

        assertThatThrownBy(() -> service.confirm(100L, staff)).isInstanceOf(ConflictException.class);
    }

    @Test
    void confirm_unknownBookingIsNotFound() {
        assertThatThrownBy(() -> service.confirm(999L, staff)).isInstanceOf(ResourceNotFoundException.class);
    }

    // ---- complete / no-show
    @Test
    void complete_afterTheStartMarksTheBookingCompleted() {
        foundConfirmed(100L, customer);
        BookingService later = build(START.plusSeconds(60));

        assertThat(later.complete(100L, staff).status()).isEqualTo(BookingStatus.COMPLETED);
    }

    @Test
    void complete_exactlyAtTheStartIsAllowed() {
        foundConfirmed(100L, customer);
        BookingService atStart = build(START);

        assertThat(atStart.complete(100L, staff).status()).isEqualTo(BookingStatus.COMPLETED);
    }

    @Test
    void complete_beforeTheStartIsAConflict() {
        Booking b = foundConfirmed(100L, customer);
        BookingService early = build(START.minusSeconds(1));

        assertThatThrownBy(() -> early.complete(100L, staff))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("started");
        assertThat(b.getStatus()).isEqualTo(BookingStatus.CONFIRMED);
    }

    @Test
    void complete_pendingBookingIsAConflict() {
        found(100L, customer);
        BookingService later = build(START.plusSeconds(60));

        assertThatThrownBy(() -> later.complete(100L, staff)).isInstanceOf(ConflictException.class);
    }

    @Test
    void complete_customerIsForbidden() {
        foundConfirmed(100L, customer);
        BookingService later = build(START.plusSeconds(60));

        assertThatThrownBy(() -> later.complete(100L, customer)).isInstanceOf(ForbiddenException.class);
    }

    @Test
    void noShow_afterTheStartMarksTheBooking() {
        foundConfirmed(100L, customer);
        BookingService later = build(START.plusSeconds(900));

        assertThat(later.noShow(100L, staff).status()).isEqualTo(BookingStatus.NO_SHOW);
    }

    @Test
    void noShow_beforeTheStartIsAConflict() {
        foundConfirmed(100L, customer);

        assertThatThrownBy(() -> service.noShow(100L, staff)).isInstanceOf(ConflictException.class);
    }

    @Test
    void noShow_customerIsForbidden() {
        foundConfirmed(100L, customer);
        BookingService later = build(START.plusSeconds(900));

        assertThatThrownBy(() -> later.noShow(100L, customer)).isInstanceOf(ForbiddenException.class);
    }

    @Test
    void noShow_unknownBookingIsNotFound() {
        assertThatThrownBy(() -> service.noShow(999L, staff)).isInstanceOf(ResourceNotFoundException.class);
    }

    // ---- get / list / agenda
    @Test
    void get_ownerAndStaffCanRead() {
        found(100L, customer);

        assertThat(service.get(100L, customer).id()).isEqualTo(100L);
        assertThat(service.get(100L, staff).id()).isEqualTo(100L);
    }

    @Test
    void get_anotherCustomerSeesNotFound() {
        found(100L, customer);

        assertThatThrownBy(() -> service.get(100L, otherCustomer)).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void listMine_wrapsThePageOfTheCustomer() {
        Pageable pageable = PageRequest.of(0, 10);
        Booking b = existing(100L, customer, START);
        when(bookings.findByCustomerId(5L, pageable)).thenReturn(new PageImpl<>(List.of(b), pageable, 1));

        PageResponse<BookingResponse> page = service.listMine(customer, pageable);

        assertThat(page.content()).hasSize(1);
        assertThat(page.totalElements()).isEqualTo(1);
        assertThat(page.content().get(0).customerId()).isEqualTo(5L);
    }

    @Test
    void agenda_staffGetsTheLocalDayAsAnInstantRange() {
        Instant from = Instant.parse("2026-03-10T23:00:00Z"); // 11 March 00:00 in Douala
        Instant to = Instant.parse("2026-03-11T23:00:00Z");
        when(bookings.findAgenda(10L, from, to)).thenReturn(List.of(existing(100L, customer, START)));

        List<BookingResponse> agenda = service.agenda(10L, WED, staff);

        assertThat(agenda).hasSize(1);
        assertThat(agenda.get(0).id()).isEqualTo(100L);
    }

    @Test
    void agenda_customerIsForbidden() {
        assertThatThrownBy(() -> service.agenda(10L, WED, customer)).isInstanceOf(ForbiddenException.class);
    }

    @Test
    void agenda_unknownProviderIsNotFound() {
        when(providers.findById(77L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.agenda(77L, WED, staff)).isInstanceOf(ResourceNotFoundException.class);
    }
}
