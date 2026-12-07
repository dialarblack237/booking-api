package com.example.booking.service;

import com.example.booking.domain.ServiceOffering;
import com.example.booking.dto.PageResponse;
import com.example.booking.dto.ServiceDtos.ServiceRequest;
import com.example.booking.dto.ServiceDtos.ServiceResponse;
import com.example.booking.exception.ConflictException;
import com.example.booking.exception.ResourceNotFoundException;
import com.example.booking.repository.ServiceOfferingRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ServiceOfferingService {

    private final ServiceOfferingRepository services;

    public ServiceOfferingService(ServiceOfferingRepository services) {
        this.services = services;
    }

    @Transactional(readOnly = true)
    public PageResponse<ServiceResponse> list(boolean includeInactive, Pageable pageable) {
        Page<ServiceOffering> page = includeInactive
                ? services.findAll(pageable)
                : services.findByActiveTrue(pageable);
        return PageResponse.of(page.map(ServiceResponse::of));
    }

    @Transactional(readOnly = true)
    public ServiceResponse get(Long id) {
        return ServiceResponse.of(find(id));
    }

    @Transactional
    public ServiceResponse create(ServiceRequest req) {
        String name = req.name().trim();
        if (services.existsByNameIgnoreCase(name)) {
            throw new ConflictException("a service with this name already exists");
        }
        ServiceOffering s = new ServiceOffering(name, clean(req.description()),
                req.durationMinutes(), req.priceMinor());
        s.setActive(req.active() == null || req.active());
        return ServiceResponse.of(services.save(s));
    }

    @Transactional
    public ServiceResponse update(Long id, ServiceRequest req) {
        ServiceOffering s = find(id);
        String name = req.name().trim();
        if (services.existsByNameIgnoreCaseAndIdNot(name, id)) {
            throw new ConflictException("a service with this name already exists");
        }
        s.setName(name);
        s.setDescription(clean(req.description()));
        s.setDurationMinutes(req.durationMinutes());
        s.setPriceMinor(req.priceMinor());
        if (req.active() != null) {
            s.setActive(req.active());
        }
        return ServiceResponse.of(services.save(s));
    }

    /** Services are never deleted (bookings refer to them); "delete" switches them off. */
    @Transactional
    public void deactivate(Long id) {
        ServiceOffering s = find(id);
        s.setActive(false);
        services.save(s);
    }

    private ServiceOffering find(Long id) {
        return services.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Service not found"));
    }

    private static String clean(String text) {
        return text == null || text.isBlank() ? null : text.trim();
    }
}
