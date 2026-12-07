package com.example.booking.controller;

import com.example.booking.dto.AvailabilityDtos.AvailabilityResponse;
import com.example.booking.service.AvailabilityService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

@RestController
@RequestMapping("/api/v1/availability")
public class AvailabilityController {

    private final AvailabilityService availability;

    public AvailabilityController(AvailabilityService availability) {
        this.availability = availability;
    }

    /** Public. Free start times for a service with a provider on a date (business time zone). */
    @GetMapping
    public AvailabilityResponse get(
            @RequestParam(name = "serviceId") Long serviceId,
            @RequestParam(name = "providerId") Long providerId,
            @RequestParam(name = "date") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return availability.availability(serviceId, providerId, date);
    }
}
