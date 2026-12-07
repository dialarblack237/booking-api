package com.example.booking.service;

import com.example.booking.config.BookingProperties;
import com.example.booking.domain.Booking;
import com.example.booking.domain.BookingStatus;
import com.example.booking.domain.Provider;
import com.example.booking.domain.Role;
import com.example.booking.domain.ServiceOffering;
import com.example.booking.domain.User;
import com.example.booking.dto.AvailabilityDtos.AvailabilityResponse;
import com.example.booking.exception.BadRequestException;
import com.example.booking.exception.ResourceNotFoundException;
import com.example.booking.repository.BookingRepository;
import com.example.booking.repository.ProviderRepository;
import com.example.booking.repository.ServiceOfferingRepository;
import com.example.booking.support.TestData;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AvailabilityServiceTest {

    private static final ZoneId DOUALA = ZoneId.of("Africa/Douala");
    private static final Instant NOW = Instant.parse("2026-03-10T08:00:00Z"); // Tuesday
    private static final LocalDate WED = LocalDate.of(2026, 3, 11);

    private ServiceOfferingRepository services;
    private ProviderRepository providers;
    private BookingRepository bookings;
    private AvailabilityService availability;

    private final User customer = TestData.user(5L, "c@example.com", Role.CUSTOMER);
    private Provider provider;
    private ServiceOffering consultation;

    @BeforeEach
    void setUp() {
        services = mock(ServiceOfferingRepository.class);
        providers = mock(ProviderRepository.class);
        bookings = mock(BookingRepository.class);
        BookingProperties props = new BookingProperties("Africa/Douala", 2, 3, 30, 90);
        availability = new AvailabilityService(services, providers, bookings, props,
                Clock.fixed(NOW, ZoneOffset.UTC));

        User staff = TestData.user(20L, "s@example.com", Role.STAFF);
        provider = TestData.provider(10L, staff, "Dr Test", 0);
        provider.addWorkingHours(DayOfWeek.WEDNESDAY, LocalTime.of(9, 0), LocalTime.of(17, 0));
        consultation = TestData.service(1L, "Consultation", 60);
        when(services.findById(1L)).thenReturn(Optional.of(consultation));
        when(providers.findById(10L)).thenReturn(Optional.of(provider));
    }

    private static Instant local(String time) {
        return WED.atTime(LocalTime.parse(time)).atZone(DOUALA).toInstant();
    }

    private List<String> startsOf(AvailabilityResponse r) {
        return r.slots().stream().map(s -> s.start().atZone(DOUALA).toLocalTime().toString()).toList();
    }

    @Test
    void availability_listsTheWholeDayWhenNothingIsBooked() {
        AvailabilityResponse r = availability.availability(1L, 10L, WED);

        assertThat(r.serviceId()).isEqualTo(1L);
        assertThat(r.providerId()).isEqualTo(10L);
        assertThat(r.date()).isEqualTo(WED);
        assertThat(r.zone()).isEqualTo("Africa/Douala");
        assertThat(r.slots()).hasSize(15); // 09:00 .. 16:00 every 30 minutes
        assertThat(startsOf(r).get(0)).isEqualTo("09:00");
        assertThat(startsOf(r).get(14)).isEqualTo("16:00");
        assertThat(r.slots().get(0).end()).isEqualTo(local("10:00"));
    }

    @Test
    void availability_removesSlotsThatCollideWithAnExistingBooking() {
        Booking busy = TestData.booking(50L, customer, provider, consultation, local("10:00"), 60);
        when(bookings.findProviderOverlapping(10L, BookingStatus.ACTIVE,
                local("00:00"), local("00:00").plus(Duration.ofDays(1)))).thenReturn(List.of(busy));

        AvailabilityResponse r = availability.availability(1L, 10L, WED);

        assertThat(startsOf(r)).doesNotContain("09:30", "10:00", "10:30");
        assertThat(startsOf(r)).contains("09:00", "11:00");
    }

    @Test
    void availability_widensTheBookingQueryByTheProviderBuffer() {
        provider.setBufferMinutes(15);

        availability.availability(1L, 10L, WED);

        verify(bookings).findProviderOverlapping(10L, BookingStatus.ACTIVE,
                local("00:00").minus(Duration.ofMinutes(15)),
                local("00:00").plus(Duration.ofDays(1)).plus(Duration.ofMinutes(15)));
    }

    @Test
    void availability_aDayOffHasNoSlots() {
        provider.addDayOff(WED, "leave");

        assertThat(availability.availability(1L, 10L, WED).slots()).isEmpty();
    }

    @Test
    void availability_aDayWithoutWorkingHoursHasNoSlots() {
        assertThat(availability.availability(1L, 10L, WED.plusDays(1)).slots()).isEmpty();
    }

    @Test
    void availability_aDateInThePastHasNoSlotsAndIsNotAnError() {
        assertThat(availability.availability(1L, 10L, LocalDate.of(2026, 3, 4)).slots()).isEmpty();
    }

    @Test
    void availability_theLongerTheServiceTheFewerTheSlots() {
        consultation.setDurationMinutes(120);

        AvailabilityResponse r = availability.availability(1L, 10L, WED);

        assertThat(r.slots()).hasSize(13); // last start 15:00
        assertThat(startsOf(r).get(12)).isEqualTo("15:00");
    }

    @Test
    void availability_unknownServiceOrProviderIsNotFound() {
        assertThatThrownBy(() -> availability.availability(99L, 10L, WED))
                .isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> availability.availability(1L, 99L, WED))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void availability_inactiveServiceOrProviderIsRejected() {
        consultation.setActive(false);
        assertThatThrownBy(() -> availability.availability(1L, 10L, WED))
                .isInstanceOf(BadRequestException.class);
        consultation.setActive(true);
        provider.setActive(false);
        assertThatThrownBy(() -> availability.availability(1L, 10L, WED))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    void availability_dateBeyondTheAdvanceLimitIsRejected() {
        LocalDate limit = LocalDate.of(2026, 3, 10).plusDays(90);

        assertThat(availability.availability(1L, 10L, limit).slots()).isNotNull();
        assertThatThrownBy(() -> availability.availability(1L, 10L, limit.plusDays(1)))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("90 days ahead");
    }
}
