package com.example.booking.repository;

import com.example.booking.domain.Booking;
import com.example.booking.domain.BookingStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;

public interface BookingRepository extends JpaRepository<Booking, Long> {

    @EntityGraph(attributePaths = {"customer", "provider", "service"})
    Page<Booking> findByCustomerId(Long customerId, Pageable pageable);

    /** Bookings of a provider in the given statuses that intersect the open interval (from, to). */
    @Query("""
            select b from Booking b
            where b.provider.id = :providerId
              and b.status in :statuses
              and b.startTime < :to
              and b.endTime > :from
            """)
    List<Booking> findProviderOverlapping(@Param("providerId") Long providerId,
                                          @Param("statuses") Collection<BookingStatus> statuses,
                                          @Param("from") Instant from,
                                          @Param("to") Instant to);

    /** Same, for one customer (a customer cannot be in two places at once). */
    @Query("""
            select b from Booking b
            where b.customer.id = :customerId
              and b.status in :statuses
              and b.startTime < :to
              and b.endTime > :from
            """)
    List<Booking> findCustomerOverlapping(@Param("customerId") Long customerId,
                                          @Param("statuses") Collection<BookingStatus> statuses,
                                          @Param("from") Instant from,
                                          @Param("to") Instant to);

    /** Bookings the customer still holds: right status and not yet finished. */
    long countByCustomerIdAndStatusInAndEndTimeAfter(Long customerId,
                                                     Collection<BookingStatus> statuses,
                                                     Instant after);

    /** Everything that starts in [from, to) for one provider, earliest first. */
    @EntityGraph(attributePaths = {"customer", "provider", "service"})
    @Query("""
            select b from Booking b
            where b.provider.id = :providerId
              and b.startTime >= :from
              and b.startTime < :to
            order by b.startTime asc, b.id asc
            """)
    List<Booking> findAgenda(@Param("providerId") Long providerId,
                             @Param("from") Instant from,
                             @Param("to") Instant to);

    /** CONFIRMED bookings starting in (now, until] whose reminder has not been sent. */
    @EntityGraph(attributePaths = {"customer", "provider", "service"})
    @Query("""
            select b from Booking b
            where b.status = :status
              and b.reminderSentAt is null
              and b.startTime > :now
              and b.startTime <= :until
            order by b.startTime asc, b.id asc
            """)
    List<Booking> findDueForReminder(@Param("status") BookingStatus status,
                                     @Param("now") Instant now,
                                     @Param("until") Instant until);

    @EntityGraph(attributePaths = {"customer", "provider", "service"})
    @Query("select b from Booking b where b.id = :id")
    java.util.Optional<Booking> findWithDetails(@Param("id") Long id);
}
