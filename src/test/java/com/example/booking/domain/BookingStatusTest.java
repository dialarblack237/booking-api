package com.example.booking.domain;

import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class BookingStatusTest {

    private static final Map<BookingStatus, Set<BookingStatus>> ALLOWED = Map.of(
            BookingStatus.PENDING, EnumSet.of(BookingStatus.CONFIRMED, BookingStatus.CANCELLED),
            BookingStatus.CONFIRMED, EnumSet.of(BookingStatus.COMPLETED, BookingStatus.NO_SHOW, BookingStatus.CANCELLED),
            BookingStatus.CANCELLED, EnumSet.noneOf(BookingStatus.class),
            BookingStatus.COMPLETED, EnumSet.noneOf(BookingStatus.class),
            BookingStatus.NO_SHOW, EnumSet.noneOf(BookingStatus.class));

    @Test
    void everyTransitionMatchesTheLifecycleTable() {
        for (BookingStatus from : BookingStatus.values()) {
            for (BookingStatus to : BookingStatus.values()) {
                assertThat(from.canTransitionTo(to))
                        .as("%s -> %s", from, to)
                        .isEqualTo(ALLOWED.get(from).contains(to));
            }
        }
    }

    @Test
    void pendingCanBeConfirmedOrCancelledOnly() {
        assertThat(BookingStatus.PENDING.canTransitionTo(BookingStatus.CONFIRMED)).isTrue();
        assertThat(BookingStatus.PENDING.canTransitionTo(BookingStatus.CANCELLED)).isTrue();
        assertThat(BookingStatus.PENDING.canTransitionTo(BookingStatus.COMPLETED)).isFalse();
        assertThat(BookingStatus.PENDING.canTransitionTo(BookingStatus.NO_SHOW)).isFalse();
    }

    @Test
    void confirmedCanBeCompletedNoShowOrCancelled() {
        assertThat(BookingStatus.CONFIRMED.canTransitionTo(BookingStatus.COMPLETED)).isTrue();
        assertThat(BookingStatus.CONFIRMED.canTransitionTo(BookingStatus.NO_SHOW)).isTrue();
        assertThat(BookingStatus.CONFIRMED.canTransitionTo(BookingStatus.CANCELLED)).isTrue();
        assertThat(BookingStatus.CONFIRMED.canTransitionTo(BookingStatus.PENDING)).isFalse();
    }

    @Test
    void finalStatusesAllowNothing() {
        for (BookingStatus finalStatus : EnumSet.of(BookingStatus.CANCELLED, BookingStatus.COMPLETED, BookingStatus.NO_SHOW)) {
            for (BookingStatus target : BookingStatus.values()) {
                assertThat(finalStatus.canTransitionTo(target)).as("%s -> %s", finalStatus, target).isFalse();
            }
        }
    }

    @Test
    void noStatusCanTransitionToItself() {
        for (BookingStatus s : BookingStatus.values()) {
            assertThat(s.canTransitionTo(s)).as(s.name()).isFalse();
        }
    }

    @Test
    void onlyPendingAndConfirmedAreActive() {
        assertThat(BookingStatus.PENDING.isActive()).isTrue();
        assertThat(BookingStatus.CONFIRMED.isActive()).isTrue();
        assertThat(BookingStatus.CANCELLED.isActive()).isFalse();
        assertThat(BookingStatus.COMPLETED.isActive()).isFalse();
        assertThat(BookingStatus.NO_SHOW.isActive()).isFalse();
    }

    @Test
    void activeSetMatchesIsActive() {
        assertThat(BookingStatus.ACTIVE).containsExactlyInAnyOrder(BookingStatus.PENDING, BookingStatus.CONFIRMED);
        for (BookingStatus s : BookingStatus.values()) {
            assertThat(BookingStatus.ACTIVE.contains(s)).isEqualTo(s.isActive());
        }
    }
}
