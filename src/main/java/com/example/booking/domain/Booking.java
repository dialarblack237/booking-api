package com.example.booking.domain;

import jakarta.persistence.*;

import java.time.Instant;

/**
 * An appointment. startTime/endTime are instants (the business zone is applied only for display
 * and for working hours). {@code activeStart} duplicates startTime while the booking is PENDING or
 * CONFIRMED and is NULL otherwise: the unique constraint on (provider_id, active_start) therefore
 * blocks two live bookings at the same start, and works the same on H2 and PostgreSQL
 * (both allow many NULLs in a unique index, so no partial index is needed).
 */
@Entity
@Table(
    name = "bookings",
    indexes = {
        @Index(name = "idx_bookings_customer", columnList = "customer_id"),
        @Index(name = "idx_bookings_provider_start", columnList = "provider_id, start_time")
    },
    uniqueConstraints = @UniqueConstraint(
        name = "uk_bookings_provider_active_start", columnNames = {"provider_id", "active_start"})
)
public class Booking extends Auditable {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "customer_id", nullable = false)
    private User customer;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "provider_id", nullable = false)
    private Provider provider;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "service_id", nullable = false)
    private ServiceOffering service;

    @Column(name = "start_time", nullable = false)
    private Instant startTime;

    @Column(name = "end_time", nullable = false)
    private Instant endTime;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private BookingStatus status = BookingStatus.PENDING;

    @Column(name = "active_start")
    private Instant activeStart;

    @Column(name = "reminder_sent_at")
    private Instant reminderSentAt;

    /** Optimistic lock: two staff members changing the same booking at once cannot both win. */
    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    public Booking() {
    }

    public Booking(User customer, Provider provider, ServiceOffering service, Instant startTime, Instant endTime) {
        this.customer = customer;
        this.provider = provider;
        this.service = service;
        this.startTime = startTime;
        this.endTime = endTime;
        this.status = BookingStatus.PENDING;
        this.activeStart = startTime;
    }

    public boolean isActive() {
        return status.isActive();
    }

    public void confirm() {
        transitionTo(BookingStatus.CONFIRMED);
    }

    public void cancel() {
        transitionTo(BookingStatus.CANCELLED);
    }

    public void complete() {
        transitionTo(BookingStatus.COMPLETED);
    }

    public void markNoShow() {
        transitionTo(BookingStatus.NO_SHOW);
    }

    public void markReminderSent(Instant when) {
        this.reminderSentAt = when;
    }

    private void transitionTo(BookingStatus target) {
        if (!status.canTransitionTo(target)) {
            throw new IllegalStateException("cannot change a booking from " + status + " to " + target);
        }
        this.status = target;
        this.activeStart = target.isActive() ? startTime : null;
    }

    public Long getId() { return id; }
    public User getCustomer() { return customer; }
    public Provider getProvider() { return provider; }
    public ServiceOffering getService() { return service; }
    public Instant getStartTime() { return startTime; }
    public Instant getEndTime() { return endTime; }
    public BookingStatus getStatus() { return status; }
    public Instant getReminderSentAt() { return reminderSentAt; }
    public Long getVersion() { return version; }
}
