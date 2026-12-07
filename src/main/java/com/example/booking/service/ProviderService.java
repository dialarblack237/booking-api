package com.example.booking.service;

import com.example.booking.domain.Provider;
import com.example.booking.domain.Role;
import com.example.booking.domain.User;
import com.example.booking.domain.WorkingHours;
import com.example.booking.dto.PageResponse;
import com.example.booking.dto.ProviderDtos.CreateProviderRequest;
import com.example.booking.dto.ProviderDtos.DayOffRequest;
import com.example.booking.dto.ProviderDtos.ProviderResponse;
import com.example.booking.dto.ProviderDtos.UpdateProviderRequest;
import com.example.booking.dto.ProviderDtos.WorkingHoursRequest;
import com.example.booking.dto.ProviderDtos.WorkingIntervalRequest;
import com.example.booking.exception.BadRequestException;
import com.example.booking.exception.ConflictException;
import com.example.booking.exception.ForbiddenException;
import com.example.booking.exception.ResourceNotFoundException;
import com.example.booking.repository.ProviderRepository;
import com.example.booking.repository.UserRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

@Service
public class ProviderService {

    private final ProviderRepository providers;
    private final UserRepository users;

    public ProviderService(ProviderRepository providers, UserRepository users) {
        this.providers = providers;
        this.users = users;
    }

    @Transactional(readOnly = true)
    public PageResponse<ProviderResponse> list(boolean includeInactive, Pageable pageable) {
        Page<Provider> page = includeInactive
                ? providers.findAll(pageable)
                : providers.findByActiveTrue(pageable);
        return PageResponse.of(page.map(ProviderResponse::of));
    }

    @Transactional(readOnly = true)
    public ProviderResponse get(Long id) {
        return ProviderResponse.of(find(id));
    }

    /** ADMIN only (SecurityConfig). The linked user must have the STAFF role. */
    @Transactional
    public ProviderResponse create(CreateProviderRequest req) {
        User user = users.findById(req.userId())
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
        if (user.getRole() != Role.STAFF) {
            throw new BadRequestException("the linked user must have the STAFF role");
        }
        if (providers.existsByUserId(user.getId())) {
            throw new ConflictException("this user is already a provider");
        }
        Provider p = new Provider(user, req.displayName().trim(), req.bufferMinutes());
        return ProviderResponse.of(providers.saveAndFlush(p));
    }

    @Transactional
    public ProviderResponse update(Long id, UpdateProviderRequest req) {
        Provider p = find(id);
        p.setDisplayName(req.displayName().trim());
        p.setBufferMinutes(req.bufferMinutes());
        if (req.active() != null) {
            p.setActive(req.active());
        }
        return ProviderResponse.of(providers.saveAndFlush(p));
    }

    /** Replaces the weekly schedule. STAFF may change only their own provider; ADMIN any. */
    @Transactional
    public ProviderResponse replaceWorkingHours(Long id, WorkingHoursRequest req, User caller) {
        Provider p = findManaged(id, caller);
        List<WorkingIntervalRequest> sorted = new ArrayList<>(req.intervals());
        for (WorkingIntervalRequest w : sorted) {
            if (!w.endTime().isAfter(w.startTime())) {
                throw new BadRequestException("endTime must be after startTime (" + w.dayOfWeek() + ")");
            }
        }
        sorted.sort(Comparator.comparing(WorkingIntervalRequest::dayOfWeek)
                .thenComparing(WorkingIntervalRequest::startTime));
        for (int i = 1; i < sorted.size(); i++) {
            WorkingIntervalRequest prev = sorted.get(i - 1);
            WorkingIntervalRequest cur = sorted.get(i);
            if (prev.dayOfWeek() == cur.dayOfWeek() && cur.startTime().isBefore(prev.endTime())) {
                throw new BadRequestException("working intervals overlap on " + cur.dayOfWeek());
            }
        }
        List<WorkingHours> fresh = new ArrayList<>();
        for (WorkingIntervalRequest w : sorted) {
            fresh.add(new WorkingHours(p, w.dayOfWeek(), w.startTime(), w.endTime()));
        }
        p.replaceWorkingHours(fresh);
        return ProviderResponse.of(providers.saveAndFlush(p));
    }

    @Transactional
    public ProviderResponse addDayOff(Long id, DayOffRequest req, User caller) {
        Provider p = findManaged(id, caller);
        if (p.isDayOff(req.date())) {
            throw new ConflictException("this date is already a day off");
        }
        String reason = req.reason() == null || req.reason().isBlank() ? null : req.reason().trim();
        p.addDayOff(req.date(), reason);
        return ProviderResponse.of(providers.saveAndFlush(p));
    }

    @Transactional
    public ProviderResponse removeDayOff(Long id, Long dayOffId, User caller) {
        Provider p = findManaged(id, caller);
        if (!p.removeDayOff(dayOffId)) {
            throw new ResourceNotFoundException("Day off not found");
        }
        return ProviderResponse.of(providers.saveAndFlush(p));
    }

    private Provider find(Long id) {
        return providers.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Provider not found"));
    }

    private Provider findManaged(Long id, User caller) {
        Provider p = find(id);
        boolean admin = caller.getRole() == Role.ADMIN;
        boolean own = p.getUser().getId().equals(caller.getId());
        if (!admin && !own) {
            throw new ForbiddenException("you can only manage your own schedule");
        }
        return p;
    }
}
