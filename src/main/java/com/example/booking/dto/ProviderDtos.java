package com.example.booking.dto;

import com.example.booking.domain.DayOff;
import com.example.booking.domain.Provider;
import com.example.booking.domain.WorkingHours;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Comparator;
import java.util.List;

public final class ProviderDtos {

    private ProviderDtos() {}

    public record CreateProviderRequest(
            @NotNull(message = "userId is required") Long userId,

            @NotBlank(message = "displayName is required")
            @Size(max = 100, message = "displayName must be at most 100 characters")
            String displayName,

            @Min(value = 0, message = "bufferMinutes must be 0 or greater")
            @Max(value = 120, message = "bufferMinutes must be at most 120")
            int bufferMinutes
    ) {}

    public record UpdateProviderRequest(
            @NotBlank(message = "displayName is required")
            @Size(max = 100, message = "displayName must be at most 100 characters")
            String displayName,

            @Min(value = 0, message = "bufferMinutes must be 0 or greater")
            @Max(value = 120, message = "bufferMinutes must be at most 120")
            int bufferMinutes,

            Boolean active
    ) {}

    public record WorkingIntervalRequest(
            @NotNull(message = "dayOfWeek is required") DayOfWeek dayOfWeek,
            @NotNull(message = "startTime is required") LocalTime startTime,
            @NotNull(message = "endTime is required") LocalTime endTime
    ) {}

    /** The whole weekly schedule; an empty list means "not working any day". */
    public record WorkingHoursRequest(
            @NotNull(message = "intervals is required")
            @Size(max = 50, message = "at most 50 intervals")
            List<@Valid @NotNull WorkingIntervalRequest> intervals
    ) {}

    public record DayOffRequest(
            @NotNull(message = "date is required") LocalDate date,
            @Size(max = 120, message = "reason must be at most 120 characters") String reason
    ) {}

    public record WorkingIntervalResponse(DayOfWeek dayOfWeek, LocalTime startTime, LocalTime endTime) {
        public static WorkingIntervalResponse of(WorkingHours w) {
            return new WorkingIntervalResponse(w.getDayOfWeek(), w.getStartTime(), w.getEndTime());
        }
    }

    public record DayOffResponse(Long id, LocalDate date, String reason) {
        public static DayOffResponse of(DayOff d) {
            return new DayOffResponse(d.getId(), d.getDate(), d.getReason());
        }
    }

    public record ProviderResponse(Long id, Long userId, String displayName, int bufferMinutes, boolean active,
                                   List<WorkingIntervalResponse> workingHours, List<DayOffResponse> daysOff) {
        public static ProviderResponse of(Provider p) {
            List<WorkingIntervalResponse> hours = p.getWorkingHours().stream()
                    .sorted(Comparator.comparing(WorkingHours::getDayOfWeek)
                            .thenComparing(WorkingHours::getStartTime))
                    .map(WorkingIntervalResponse::of)
                    .toList();
            List<DayOffResponse> off = p.getDaysOff().stream()
                    .sorted(Comparator.comparing(DayOff::getDate))
                    .map(DayOffResponse::of)
                    .toList();
            return new ProviderResponse(p.getId(), p.getUser().getId(), p.getDisplayName(),
                    p.getBufferMinutes(), p.isActive(), hours, off);
        }
    }
}
