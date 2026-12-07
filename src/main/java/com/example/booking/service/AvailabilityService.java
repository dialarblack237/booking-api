package com.example.booking.service;

import com.example.booking.availability.SlotCalculator;
import com.example.booking.availability.SlotCalculator.Busy;
import com.example.booking.availability.SlotCalculator.Slot;
import com.example.booking.availability.SlotCalculator.WorkingInterval;
import com.example.booking.config.BookingProperties;
import com.example.booking.domain.Booking;
import com.example.booking.domain.BookingStatus;
import com.example.booking.domain.Provider;
import com.example.booking.domain.ServiceOffering;
import com.example.booking.dto.AvailabilityDtos.AvailabilityResponse;
import com.example.booking.dto.AvailabilityDtos.SlotResponse;
import com.example.booking.exception.BadRequestException;
import com.example.booking.exception.ResourceNotFoundException;
import com.example.booking.repository.BookingRepository;
import com.example.booking.repository.ProviderRepository;
import com.example.booking.repository.ServiceOfferingRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

/** Loads the data and hands it to the pure SlotCalculator. */
@Service
public class AvailabilityService {

    private final ServiceOfferingRepository services;
    private final ProviderRepository providers;
    private final BookingRepository bookings;
    private final BookingProperties props;
    private final Clock clock;
    private final SlotCalculator calculator;

    public AvailabilityService(ServiceOfferingRepository services,
                               ProviderRepository providers,
                               BookingRepository bookings,
                               BookingProperties props,
                               Clock clock) {
        this.services = services;
        this.providers = providers;
        this.bookings = bookings;
        this.props = props;
        this.clock = clock;
        this.calculator = new SlotCalculator(clock);
    }

    @Transactional(readOnly = true)
    public AvailabilityResponse availability(Long serviceId, Long providerId, LocalDate date) {
        ServiceOffering service = findActiveService(serviceId);
        Provider provider = findActiveProvider(providerId);
        checkDate(date);
        List<SlotResponse> slots = freeSlots(service, provider, date).stream()
                .map(s -> new SlotResponse(s.start(), s.end()))
                .toList();
        return new AvailabilityResponse(serviceId, providerId, date, props.zone(), slots);
    }

    /** Free slots for the given day (interpreted in the business zone). Must run in a transaction. */
    List<Slot> freeSlots(ServiceOffering service, Provider provider, LocalDate date) {
        ZoneId zone = props.zoneId();
        int buffer = provider.getBufferMinutes();
        Instant dayStart = date.atStartOfDay(zone).toInstant();
        Instant dayEnd = date.plusDays(1).atStartOfDay(zone).toInstant();

        List<Busy> busy = bookings.findProviderOverlapping(provider.getId(), BookingStatus.ACTIVE,
                        dayStart.minus(Duration.ofMinutes(buffer)), dayEnd.plus(Duration.ofMinutes(buffer)))
                .stream()
                .map((Booking b) -> new Busy(b.getStartTime(), b.getEndTime()))
                .toList();
        List<WorkingInterval> hours = provider.getWorkingHours().stream()
                .map(w -> new WorkingInterval(w.getDayOfWeek(), w.getStartTime(), w.getEndTime()))
                .toList();

        return calculator.freeSlots(date, zone, service.getDurationMinutes(), buffer,
                props.slotStepMinutes(), hours, provider.isDayOff(date), busy);
    }

    ServiceOffering findActiveService(Long id) {
        ServiceOffering s = services.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Service not found"));
        if (!s.isActive()) {
            throw new BadRequestException("this service is not available");
        }
        return s;
    }

    Provider findActiveProvider(Long id) {
        Provider p = providers.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Provider not found"));
        if (!p.isActive()) {
            throw new BadRequestException("this provider is not available");
        }
        return p;
    }

    /** Dates in the past simply have no slots; dates too far ahead are rejected. */
    void checkDate(LocalDate date) {
        LocalDate today = LocalDate.now(clock.withZone(props.zoneId()));
        if (date.isAfter(today.plusDays(props.maxAdvanceDays()))) {
            throw new BadRequestException("bookings can be made at most " + props.maxAdvanceDays() + " days ahead");
        }
    }
}
