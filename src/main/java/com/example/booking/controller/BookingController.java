package com.example.booking.controller;

import com.example.booking.domain.User;
import com.example.booking.dto.BookingDtos.BookingResponse;
import com.example.booking.dto.BookingDtos.CreateBookingRequest;
import com.example.booking.dto.PageResponse;
import com.example.booking.service.BookingService;
import com.example.booking.util.PageRequests;
import jakarta.validation.Valid;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Set;

@RestController
@RequestMapping("/api/v1/bookings")
public class BookingController {

    static final Set<String> SORTABLE = Set.of("startTime", "createdAt", "status");

    private final BookingService bookingService;

    public BookingController(BookingService bookingService) {
        this.bookingService = bookingService;
    }

    @PostMapping
    public ResponseEntity<BookingResponse> create(@Valid @RequestBody CreateBookingRequest req,
                                                  @AuthenticationPrincipal User caller) {
        BookingResponse created = bookingService.create(req, caller);
        return ResponseEntity.status(HttpStatus.CREATED)
                .header("Location", "/api/v1/bookings/" + created.id())
                .body(created);
    }

    @GetMapping("/me")
    public PageResponse<BookingResponse> mine(
            @RequestParam(name = "page", defaultValue = "0") int page,
            @RequestParam(name = "size", defaultValue = "20") int size,
            @RequestParam(name = "sort", required = false) String sort,
            @AuthenticationPrincipal User caller) {
        var pageable = PageRequests.of(page, size, sort, SORTABLE, Sort.by(Sort.Direction.DESC, "startTime"));
        return bookingService.listMine(caller, pageable);
    }

    @GetMapping("/{id}")
    public BookingResponse get(@PathVariable("id") Long id, @AuthenticationPrincipal User caller) {
        return bookingService.get(id, caller);
    }

    @PostMapping("/{id}/cancel")
    public BookingResponse cancel(@PathVariable("id") Long id, @AuthenticationPrincipal User caller) {
        return bookingService.cancel(id, caller);
    }

    /** STAFF or ADMIN (enforced in SecurityConfig). */
    @PostMapping("/{id}/confirm")
    public BookingResponse confirm(@PathVariable("id") Long id, @AuthenticationPrincipal User caller) {
        return bookingService.confirm(id, caller);
    }

    @PostMapping("/{id}/complete")
    public BookingResponse complete(@PathVariable("id") Long id, @AuthenticationPrincipal User caller) {
        return bookingService.complete(id, caller);
    }

    @PostMapping("/{id}/no-show")
    public BookingResponse noShow(@PathVariable("id") Long id, @AuthenticationPrincipal User caller) {
        return bookingService.noShow(id, caller);
    }
}
