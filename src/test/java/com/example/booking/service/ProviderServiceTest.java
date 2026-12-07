package com.example.booking.service;

import com.example.booking.domain.DayOff;
import com.example.booking.domain.Provider;
import com.example.booking.domain.Role;
import com.example.booking.domain.User;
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
import com.example.booking.support.TestData;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ProviderServiceTest {

    private ProviderRepository providers;
    private UserRepository users;
    private ProviderService service;

    private final User staff = TestData.user(20L, "staff@example.com", Role.STAFF);
    private final User otherStaff = TestData.user(21L, "staff2@example.com", Role.STAFF);
    private final User admin = TestData.user(30L, "admin@example.com", Role.ADMIN);
    private final User customer = TestData.user(5L, "customer@example.com", Role.CUSTOMER);

    private Provider provider;

    @BeforeEach
    void setUp() {
        providers = mock(ProviderRepository.class);
        users = mock(UserRepository.class);
        service = new ProviderService(providers, users);
        provider = TestData.provider(10L, staff, "Dr Test", 10);
        when(providers.findById(10L)).thenReturn(Optional.of(provider));
        when(providers.saveAndFlush(any(Provider.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    private static WorkingIntervalRequest interval(DayOfWeek day, String from, String to) {
        return new WorkingIntervalRequest(day, LocalTime.parse(from), LocalTime.parse(to));
    }

    // ---- create
    @Test
    void create_linksAStaffUserAndTrimsTheName() {
        when(users.findById(20L)).thenReturn(Optional.of(staff));

        ProviderResponse r = service.create(new CreateProviderRequest(20L, "  Dr New  ", 15));

        assertThat(r.displayName()).isEqualTo("Dr New");
        assertThat(r.bufferMinutes()).isEqualTo(15);
        assertThat(r.userId()).isEqualTo(20L);
        assertThat(r.active()).isTrue();
        assertThat(r.workingHours()).isEmpty();
        assertThat(r.daysOff()).isEmpty();
    }

    @Test
    void create_unknownUserIsNotFound() {
        when(users.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.create(new CreateProviderRequest(99L, "Dr", 0)))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void create_rejectsAUserWhoIsNotStaff() {
        when(users.findById(5L)).thenReturn(Optional.of(customer));

        assertThatThrownBy(() -> service.create(new CreateProviderRequest(5L, "Dr", 0)))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("STAFF");
        verify(providers, never()).saveAndFlush(any(Provider.class));
    }

    @Test
    void create_rejectsAnAdminUserBecauseOnlyStaffIsAccepted() {
        when(users.findById(30L)).thenReturn(Optional.of(admin));

        assertThatThrownBy(() -> service.create(new CreateProviderRequest(30L, "Dr", 0)))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    void create_rejectsAUserWhoIsAlreadyAProvider() {
        when(users.findById(20L)).thenReturn(Optional.of(staff));
        when(providers.existsByUserId(20L)).thenReturn(true);

        assertThatThrownBy(() -> service.create(new CreateProviderRequest(20L, "Dr", 0)))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("already a provider");
        verify(providers, never()).saveAndFlush(any(Provider.class));
    }

    // ---- list / get
    @Test
    void list_activeOnlyUsesTheActiveQuery() {
        Pageable pageable = PageRequest.of(0, 10);
        when(providers.findByActiveTrue(pageable)).thenReturn(new PageImpl<>(List.of(provider), pageable, 1));

        PageResponse<ProviderResponse> page = service.list(false, pageable);

        assertThat(page.content()).hasSize(1);
        assertThat(page.totalElements()).isEqualTo(1);
        verify(providers, never()).findAll(pageable);
    }

    @Test
    void list_includingInactiveUsesFindAll() {
        Pageable pageable = PageRequest.of(0, 10);
        Provider inactive = TestData.provider(11L, otherStaff, "Dr Off", 0);
        inactive.setActive(false);
        when(providers.findAll(pageable)).thenReturn(new PageImpl<>(List.of(provider, inactive), pageable, 2));

        PageResponse<ProviderResponse> page = service.list(true, pageable);

        assertThat(page.content()).hasSize(2);
        assertThat(page.content().get(1).active()).isFalse();
    }

    @Test
    void get_returnsTheProvider() {
        ProviderResponse r = service.get(10L);

        assertThat(r.id()).isEqualTo(10L);
        assertThat(r.displayName()).isEqualTo("Dr Test");
    }

    @Test
    void get_unknownProviderIsNotFound() {
        assertThatThrownBy(() -> service.get(99L)).isInstanceOf(ResourceNotFoundException.class);
    }

    // ---- update
    @Test
    void update_changesNameBufferAndActiveFlag() {
        ProviderResponse r = service.update(10L, new UpdateProviderRequest("  Dr Renamed ", 20, false));

        assertThat(r.displayName()).isEqualTo("Dr Renamed");
        assertThat(r.bufferMinutes()).isEqualTo(20);
        assertThat(r.active()).isFalse();
    }

    @Test
    void update_leavesActiveUntouchedWhenNull() {
        provider.setActive(false);

        ProviderResponse r = service.update(10L, new UpdateProviderRequest("Dr Test", 10, null));

        assertThat(r.active()).isFalse();
    }

    @Test
    void update_unknownProviderIsNotFound() {
        assertThatThrownBy(() -> service.update(99L, new UpdateProviderRequest("Dr", 0, null)))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    // ---- working hours
    @Test
    void replaceWorkingHours_ownerStoresTheScheduleSorted() {
        WorkingHoursRequest req = new WorkingHoursRequest(List.of(
                interval(DayOfWeek.WEDNESDAY, "14:00", "17:00"),
                interval(DayOfWeek.MONDAY, "09:00", "12:00"),
                interval(DayOfWeek.WEDNESDAY, "09:00", "12:00")));

        ProviderResponse r = service.replaceWorkingHours(10L, req, staff);

        assertThat(r.workingHours()).hasSize(3);
        assertThat(r.workingHours().get(0).dayOfWeek()).isEqualTo(DayOfWeek.MONDAY);
        assertThat(r.workingHours().get(1).startTime()).isEqualTo(LocalTime.of(9, 0));
        assertThat(r.workingHours().get(2).startTime()).isEqualTo(LocalTime.of(14, 0));
    }

    @Test
    void replaceWorkingHours_replacesThePreviousSchedule() {
        provider.addWorkingHours(DayOfWeek.FRIDAY, LocalTime.of(8, 0), LocalTime.of(9, 0));

        ProviderResponse r = service.replaceWorkingHours(10L,
                new WorkingHoursRequest(List.of(interval(DayOfWeek.TUESDAY, "10:00", "11:00"))), staff);

        assertThat(r.workingHours()).hasSize(1);
        assertThat(r.workingHours().get(0).dayOfWeek()).isEqualTo(DayOfWeek.TUESDAY);
    }

    @Test
    void replaceWorkingHours_emptyListClearsTheSchedule() {
        provider.addWorkingHours(DayOfWeek.FRIDAY, LocalTime.of(8, 0), LocalTime.of(9, 0));

        ProviderResponse r = service.replaceWorkingHours(10L, new WorkingHoursRequest(List.of()), admin);

        assertThat(r.workingHours()).isEmpty();
    }

    @Test
    void replaceWorkingHours_rejectsEndNotAfterStart() {
        WorkingHoursRequest equal = new WorkingHoursRequest(List.of(interval(DayOfWeek.MONDAY, "09:00", "09:00")));
        WorkingHoursRequest reversed = new WorkingHoursRequest(List.of(interval(DayOfWeek.MONDAY, "10:00", "09:00")));

        assertThatThrownBy(() -> service.replaceWorkingHours(10L, equal, staff))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("endTime must be after startTime");
        assertThatThrownBy(() -> service.replaceWorkingHours(10L, reversed, staff))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    void replaceWorkingHours_rejectsOverlappingIntervalsOnTheSameDay() {
        WorkingHoursRequest req = new WorkingHoursRequest(List.of(
                interval(DayOfWeek.MONDAY, "09:00", "12:00"),
                interval(DayOfWeek.MONDAY, "11:59", "14:00")));

        assertThatThrownBy(() -> service.replaceWorkingHours(10L, req, staff))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("overlap");
    }

    @Test
    void replaceWorkingHours_allowsTouchingIntervalsAndSameTimesOnDifferentDays() {
        WorkingHoursRequest req = new WorkingHoursRequest(List.of(
                interval(DayOfWeek.MONDAY, "09:00", "12:00"),
                interval(DayOfWeek.MONDAY, "12:00", "14:00"),
                interval(DayOfWeek.TUESDAY, "09:00", "12:00")));

        assertThat(service.replaceWorkingHours(10L, req, staff).workingHours()).hasSize(3);
    }

    @Test
    void replaceWorkingHours_anotherStaffMemberIsForbidden() {
        WorkingHoursRequest req = new WorkingHoursRequest(List.of(interval(DayOfWeek.MONDAY, "09:00", "12:00")));

        assertThatThrownBy(() -> service.replaceWorkingHours(10L, req, otherStaff))
                .isInstanceOf(ForbiddenException.class);
        verify(providers, never()).saveAndFlush(any(Provider.class));
    }

    @Test
    void replaceWorkingHours_adminMayChangeAnyProvider() {
        WorkingHoursRequest req = new WorkingHoursRequest(List.of(interval(DayOfWeek.MONDAY, "09:00", "12:00")));

        assertThat(service.replaceWorkingHours(10L, req, admin).workingHours()).hasSize(1);
    }

    @Test
    void replaceWorkingHours_unknownProviderIsNotFound() {
        assertThatThrownBy(() -> service.replaceWorkingHours(99L, new WorkingHoursRequest(List.of()), admin))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    // ---- days off
    @Test
    void addDayOff_storesTheDateAndTrimsTheReason() {
        LocalDate date = LocalDate.of(2026, 5, 1);

        ProviderResponse r = service.addDayOff(10L, new DayOffRequest(date, "  Labour day "), staff);

        assertThat(r.daysOff()).hasSize(1);
        assertThat(r.daysOff().get(0).date()).isEqualTo(date);
        assertThat(r.daysOff().get(0).reason()).isEqualTo("Labour day");
    }

    @Test
    void addDayOff_blankReasonBecomesNull() {
        ProviderResponse r = service.addDayOff(10L, new DayOffRequest(LocalDate.of(2026, 5, 1), "   "), staff);

        assertThat(r.daysOff().get(0).reason()).isNull();
    }

    @Test
    void addDayOff_duplicateDateIsAConflict() {
        LocalDate date = LocalDate.of(2026, 5, 1);
        provider.addDayOff(date, null);

        assertThatThrownBy(() -> service.addDayOff(10L, new DayOffRequest(date, null), staff))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void addDayOff_anotherStaffMemberIsForbidden() {
        assertThatThrownBy(() -> service.addDayOff(10L, new DayOffRequest(LocalDate.of(2026, 5, 1), null), otherStaff))
                .isInstanceOf(ForbiddenException.class);
    }

    @Test
    void removeDayOff_removesTheMatchingEntry() {
        DayOff off = provider.addDayOff(LocalDate.of(2026, 5, 1), "x");
        ReflectionTestUtils.setField(off, "id", 77L);

        ProviderResponse r = service.removeDayOff(10L, 77L, admin);

        assertThat(r.daysOff()).isEmpty();
    }

    @Test
    void removeDayOff_unknownEntryIsNotFound() {
        assertThatThrownBy(() -> service.removeDayOff(10L, 123L, staff))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("Day off");
    }

    @Test
    void removeDayOff_anotherStaffMemberIsForbidden() {
        assertThatThrownBy(() -> service.removeDayOff(10L, 77L, otherStaff))
                .isInstanceOf(ForbiddenException.class);
    }
}
