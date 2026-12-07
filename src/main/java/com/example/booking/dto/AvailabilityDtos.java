package com.example.booking.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public final class AvailabilityDtos {

    private AvailabilityDtos() {}

    public record SlotResponse(Instant start, Instant end) {}

    public record AvailabilityResponse(Long serviceId, Long providerId, LocalDate date,
                                       String zone, List<SlotResponse> slots) {}
}
