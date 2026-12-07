package com.example.booking.dto;

import com.example.booking.domain.Booking;
import com.example.booking.domain.BookingStatus;
import jakarta.validation.constraints.NotNull;

import java.time.Instant;

public final class BookingDtos {

    private BookingDtos() {}

    public record CreateBookingRequest(
            @NotNull(message = "serviceId is required") Long serviceId,
            @NotNull(message = "providerId is required") Long providerId,
            @NotNull(message = "startTime is required") Instant startTime
    ) {}

    public record BookingResponse(
            Long id,
            Long customerId,
            String customerEmail,
            Long providerId,
            String providerName,
            Long serviceId,
            String serviceName,
            Instant startTime,
            Instant endTime,
            BookingStatus status,
            Instant reminderSentAt,
            Instant createdAt
    ) {
        public static BookingResponse of(Booking b) {
            return new BookingResponse(b.getId(),
                    b.getCustomer().getId(), b.getCustomer().getEmail(),
                    b.getProvider().getId(), b.getProvider().getDisplayName(),
                    b.getService().getId(), b.getService().getName(),
                    b.getStartTime(), b.getEndTime(), b.getStatus(),
                    b.getReminderSentAt(), b.getCreatedAt());
        }
    }
}
