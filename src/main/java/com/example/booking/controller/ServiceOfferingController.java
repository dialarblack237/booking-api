package com.example.booking.controller;

import com.example.booking.domain.User;
import com.example.booking.dto.PageResponse;
import com.example.booking.dto.ServiceDtos.ServiceRequest;
import com.example.booking.dto.ServiceDtos.ServiceResponse;
import com.example.booking.service.ServiceOfferingService;
import com.example.booking.util.PageRequests;
import jakarta.validation.Valid;
import org.springframework.data.domain.Sort;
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

import java.util.Set;

@RestController
@RequestMapping("/api/v1/services")
public class ServiceOfferingController {

    static final Set<String> SORTABLE = Set.of("name", "durationMinutes", "priceMinor");

    private final ServiceOfferingService service;

    public ServiceOfferingController(ServiceOfferingService service) {
        this.service = service;
    }

    /** Public. Only active services, unless a signed-in staff member passes includeInactive=true. */
    @GetMapping
    public PageResponse<ServiceResponse> list(
            @RequestParam(name = "includeInactive", defaultValue = "false") boolean includeInactive,
            @RequestParam(name = "page", defaultValue = "0") int page,
            @RequestParam(name = "size", defaultValue = "20") int size,
            @RequestParam(name = "sort", required = false) String sort,
            @AuthenticationPrincipal User caller) {
        var pageable = PageRequests.of(page, size, sort, SORTABLE, Sort.by(Sort.Direction.ASC, "name"));
        boolean staff = caller != null && caller.getRole().isStaff();
        return service.list(includeInactive && staff, pageable);
    }

    @GetMapping("/{id}")
    public ServiceResponse get(@PathVariable("id") Long id) {
        return service.get(id);
    }

    /** STAFF or ADMIN (enforced in SecurityConfig). */
    @PostMapping
    public ResponseEntity<ServiceResponse> create(@Valid @RequestBody ServiceRequest req) {
        ServiceResponse created = service.create(req);
        return ResponseEntity.status(HttpStatus.CREATED)
                .header("Location", "/api/v1/services/" + created.id())
                .body(created);
    }

    @PutMapping("/{id}")
    public ServiceResponse update(@PathVariable("id") Long id, @Valid @RequestBody ServiceRequest req) {
        return service.update(id, req);
    }

    /** Switches the service off (bookings keep pointing at it). */
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deactivate(@PathVariable("id") Long id) {
        service.deactivate(id);
        return ResponseEntity.noContent().build();
    }
}
