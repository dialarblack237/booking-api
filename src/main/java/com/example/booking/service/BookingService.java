package com.example.booking.service;

import com.example.booking.availability.SlotCalculator.Slot;
import com.example.booking.config.BookingProperties;
import com.example.booking.domain.Booking;
import com.example.booking.domain.BookingStatus;
import com.example.booking.domain.Provider;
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
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

@Service
public class BookingService {

    private final BookingRepository bookings;
    private final ProviderRepository providers;
    private final AvailabilityService availability;
    private final BookingProperties props;
    private final Clock clock;

    public BookingService(BookingRepository bookings,
                          ProviderRepository providers,
                          AvailabilityService availability,
                          BookingProperties props,
                          Clock clock) {
        this.bookings = bookings;
        this.providers = providers;
        this.availability = availability;
        this.props = props;
        this.clock = clock;
    }

    /**
     * Creates a PENDING booking. Overlaps are checked here inside the transaction; the unique
     * constraint on (provider_id, active_start) is the safety net for two requests racing.
     */
    @Transactional
    public BookingResponse create(CreateBookingRequest req, User customer) {
        ServiceOffering service = availability.findActiveService(req.serviceId());
        Provider provider = availability.findActiveProvider(req.providerId());

        Instant now = clock.instant();
        Instant start = req.startTime();
        if (!start.isAfter(now)) {
            throw new BadRequestException("startTime must be in the future");
        }
        ZoneId zone = props.zoneId();
        LocalDate date = start.atZone(zone).toLocalDate();
        availability.checkDate(date);
        Instant end = start.plus(Duration.ofMinutes(service.getDurationMinutes()));

        long held = bookings.countByCustomerIdAndStatusInAndEndTimeAfter(
                customer.getId(), BookingStatus.ACTIVE, now);
        if (held >= props.maxActivePerCustomer()) {
            throw new ConflictException("booking limit reached (" + props.maxActivePerCustomer()
                    + " active bookings at a time)");
        }
        if (!bookings.findCustomerOverlapping(customer.getId(), BookingStatus.ACTIVE, start, end).isEmpty()) {
            throw new ConflictException("you already have a booking at that time");
        }

        Duration buffer = Duration.ofMinutes(provider.getBufferMinutes());
        if (!bookings.findProviderOverlapping(provider.getId(), BookingStatus.ACTIVE,
                start.minus(buffer), end.plus(buffer)).isEmpty()) {
            throw new ConflictException("this time is no longer available");
        }

        List<Slot> free = availability.freeSlots(service, provider, date);
        boolean offered = free.stream().anyMatch(s -> s.start().equals(start));
        if (!offered) {
            throw new BadRequestException(
                    "startTime is not an available slot (outside working hours, day off or not on the slot grid)");
        }

        Booking saved = bookings.saveAndFlush(new Booking(customer, provider, service, start, end));
        return BookingResponse.of(saved);
    }

    @Transactional(readOnly = true)
    public PageResponse<BookingResponse> listMine(User customer, Pageable pageable) {
        Page<Booking> page = bookings.findByCustomerId(customer.getId(), pageable);
        return PageResponse.of(page.map(BookingResponse::of));
    }

    /** The owner and any staff member can read a booking; everyone else gets 404. */
    @Transactional(readOnly = true)
    public BookingResponse get(Long id, User caller) {
        return BookingResponse.of(findVisible(id, caller));
    }

    /**
     * A customer can cancel their own booking until cancellationWindowHours before the start;
     * staff and admin can cancel any active booking at any time.
     */
    @Transactional
    public BookingResponse cancel(Long id, User caller) {
        Booking b = findVisible(id, caller);
        requireTransition(b, BookingStatus.CANCELLED);
        if (!caller.getRole().isStaff()) {
            Instant cutoff = b.getStartTime().minus(Duration.ofHours(props.cancellationWindowHours()));
            if (clock.instant().isAfter(cutoff)) {
                throw new ConflictException("bookings can only be cancelled at least "
                        + props.cancellationWindowHours() + " hours before the start; please contact the clinic");
            }
        }
        b.cancel();
        return BookingResponse.of(b);
    }

    @Transactional
    public BookingResponse confirm(Long id, User caller) {
        Booking b = findForStaff(id, caller);
        requireTransition(b, BookingStatus.CONFIRMED);
        b.confirm();
        return BookingResponse.of(b);
    }

    /** Only once the appointment has started. */
    @Transactional
    public BookingResponse complete(Long id, User caller) {
        Booking b = findForStaff(id, caller);
        requireTransition(b, BookingStatus.COMPLETED);
        requireStarted(b);
        b.complete();
        return BookingResponse.of(b);
    }

    /** Only once the appointment has started. */
    @Transactional
    public BookingResponse noShow(Long id, User caller) {
        Booking b = findForStaff(id, caller);
        requireTransition(b, BookingStatus.NO_SHOW);
        requireStarted(b);
        b.markNoShow();
        return BookingResponse.of(b);
    }

    /** All bookings of one provider starting on the given local date (business zone). */
    @Transactional(readOnly = true)
    public List<BookingResponse> agenda(Long providerId, LocalDate date, User caller) {
        if (!caller.getRole().isStaff()) {
            throw new ForbiddenException("staff only");
        }
        providers.findById(providerId)
                .orElseThrow(() -> new ResourceNotFoundException("Provider not found"));
        ZoneId zone = props.zoneId();
        Instant from = date.atStartOfDay(zone).toInstant();
        Instant to = date.plusDays(1).atStartOfDay(zone).toInstant();
        return bookings.findAgenda(providerId, from, to).stream().map(BookingResponse::of).toList();
    }

    private Booking findVisible(Long id, User caller) {
        Booking b = bookings.findWithDetails(id)
                .orElseThrow(() -> new ResourceNotFoundException("Booking not found"));
        boolean owner = b.getCustomer().getId().equals(caller.getId());
        if (!owner && !caller.getRole().isStaff()) {
            throw new ResourceNotFoundException("Booking not found");
        }
        return b;
    }

    private Booking findForStaff(Long id, User caller) {
        if (!caller.getRole().isStaff()) {
            throw new ForbiddenException("staff only");
        }
        return findVisible(id, caller);
    }

    private static void requireTransition(Booking b, BookingStatus target) {
        if (!b.getStatus().canTransitionTo(target)) {
            throw new ConflictException("cannot change a booking from " + b.getStatus() + " to " + target);
        }
    }

    private void requireStarted(Booking b) {
        if (clock.instant().isBefore(b.getStartTime())) {
            throw new ConflictException("this can only be done once the appointment has started");
        }
    }
}
