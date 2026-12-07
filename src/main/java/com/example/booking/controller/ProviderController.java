package com.example.booking.controller;

import com.example.booking.domain.User;
import com.example.booking.dto.BookingDtos.BookingResponse;
import com.example.booking.dto.PageResponse;
import com.example.booking.dto.ProviderDtos.CreateProviderRequest;
import com.example.booking.dto.ProviderDtos.DayOffRequest;
import com.example.booking.dto.ProviderDtos.ProviderResponse;
import com.example.booking.dto.ProviderDtos.UpdateProviderRequest;
import com.example.booking.dto.ProviderDtos.WorkingHoursRequest;
import com.example.booking.service.BookingService;
import com.example.booking.service.ProviderService;
import com.example.booking.util.PageRequests;
import jakarta.validation.Valid;
import org.springframework.data.domain.Sort;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;

@RestController
@RequestMapping("/api/v1/providers")
public class ProviderController {

    static final Set<String> SORTABLE = Set.of("displayName", "createdAt");

    private final ProviderService providerService;
    private final BookingService bookingService;

    public ProviderController(ProviderService providerService, BookingService bookingService) {
        this.providerService = providerService;
        this.bookingService = bookingService;
    }

    /** Public. Only active providers, unless a signed-in staff member passes includeInactive=true. */
    @GetMapping
    public PageResponse<ProviderResponse> list(
            @RequestParam(name = "includeInactive", defaultValue = "false") boolean includeInactive,
            @RequestParam(name = "page", defaultValue = "0") int page,
            @RequestParam(name = "size", defaultValue = "20") int size,
            @RequestParam(name = "sort", required = false) String sort,
            @AuthenticationPrincipal User caller) {
        var pageable = PageRequests.of(page, size, sort, SORTABLE, Sort.by(Sort.Direction.ASC, "displayName"));
        boolean staff = caller != null && caller.getRole().isStaff();
        return providerService.list(includeInactive && staff, pageable);
    }

    @GetMapping("/{id}")
    public ProviderResponse get(@PathVariable("id") Long id) {
        return providerService.get(id);
    }

    /** ADMIN only (SecurityConfig). */
    @PostMapping
    public ResponseEntity<ProviderResponse> create(@Valid @RequestBody CreateProviderRequest req) {
        ProviderResponse created = providerService.create(req);
        return ResponseEntity.status(HttpStatus.CREATED)
                .header("Location", "/api/v1/providers/" + created.id())
                .body(created);
    }

    /** ADMIN only (SecurityConfig). */
    @PutMapping("/{id}")
    public ProviderResponse update(@PathVariable("id") Long id, @Valid @RequestBody UpdateProviderRequest req) {
        return providerService.update(id, req);
    }

    /** STAFF (own provider only) or ADMIN. Replaces the whole weekly schedule. */
    @PutMapping("/{id}/working-hours")
    public ProviderResponse replaceWorkingHours(@PathVariable("id") Long id,
                                                @Valid @RequestBody WorkingHoursRequest req,
                                                @AuthenticationPrincipal User caller) {
        return providerService.replaceWorkingHours(id, req, caller);
    }

    @PostMapping("/{id}/days-off")
    public ResponseEntity<ProviderResponse> addDayOff(@PathVariable("id") Long id,
                                                      @Valid @RequestBody DayOffRequest req,
                                                      @AuthenticationPrincipal User caller) {
        return ResponseEntity.status(HttpStatus.CREATED).body(providerService.addDayOff(id, req, caller));
    }

    @DeleteMapping("/{id}/days-off/{dayOffId}")
    public ProviderResponse removeDayOff(@PathVariable("id") Long id,
                                         @PathVariable("dayOffId") Long dayOffId,
                                         @AuthenticationPrincipal User caller) {
        return providerService.removeDayOff(id, dayOffId, caller);
    }

    /** STAFF or ADMIN: all bookings of this provider on a date (business time zone). */
    @GetMapping("/{id}/agenda")
    public List<BookingResponse> agenda(
            @PathVariable("id") Long id,
            @RequestParam(name = "date") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @AuthenticationPrincipal User caller) {
        return bookingService.agenda(id, date, caller);
    }
}
