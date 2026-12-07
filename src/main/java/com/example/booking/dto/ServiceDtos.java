package com.example.booking.dto;

import com.example.booking.domain.ServiceOffering;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public final class ServiceDtos {

    private ServiceDtos() {}

    /** Used for create and update. On create, "active" defaults to true when omitted. */
    public record ServiceRequest(
            @NotBlank(message = "name is required")
            @Size(max = 100, message = "name must be at most 100 characters")
            String name,

            @Size(max = 500, message = "description must be at most 500 characters")
            String description,

            @Min(value = 5, message = "durationMinutes must be at least 5")
            @Max(value = 480, message = "durationMinutes must be at most 480")
            int durationMinutes,

            @Min(value = 0, message = "priceMinor must be 0 or greater")
            long priceMinor,

            Boolean active
    ) {}

    public record ServiceResponse(Long id, String name, String description,
                                  int durationMinutes, long priceMinor, boolean active) {
        public static ServiceResponse of(ServiceOffering s) {
            return new ServiceResponse(s.getId(), s.getName(), s.getDescription(),
                    s.getDurationMinutes(), s.getPriceMinor(), s.isActive());
        }
    }
}
