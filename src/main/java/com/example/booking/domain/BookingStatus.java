package com.example.booking.domain;

import java.util.EnumSet;
import java.util.Set;

/**
 * Lifecycle of a booking:
 * PENDING -> CONFIRMED | CANCELLED; CONFIRMED -> COMPLETED | NO_SHOW | CANCELLED.
 * COMPLETED, NO_SHOW and CANCELLED are final.
 */
public enum BookingStatus {
    PENDING,
    CONFIRMED,
    CANCELLED,
    COMPLETED,
    NO_SHOW;

    /** Statuses that still occupy the provider's calendar. */
    public static final Set<BookingStatus> ACTIVE = EnumSet.of(PENDING, CONFIRMED);

    public boolean isActive() {
        return this == PENDING || this == CONFIRMED;
    }

    public boolean canTransitionTo(BookingStatus target) {
        return switch (this) {
            case PENDING -> target == CONFIRMED || target == CANCELLED;
            case CONFIRMED -> target == COMPLETED || target == NO_SHOW || target == CANCELLED;
            case CANCELLED, COMPLETED, NO_SHOW -> false;
        };
    }
}
