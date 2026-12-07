package com.example.booking;

import com.example.booking.domain.Booking;
import com.example.booking.domain.BookingStatus;
import com.example.booking.domain.Provider;
import com.example.booking.domain.Role;
import com.example.booking.domain.ServiceOffering;
import com.example.booking.domain.User;
import com.example.booking.repository.BookingRepository;
import com.example.booking.repository.ProviderRepository;
import com.example.booking.repository.ServiceOfferingRepository;
import com.example.booking.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Runs the real Flyway migration and asks Hibernate to VALIDATE the entities against it,
 * so a mismatch between V1__init.sql and the entities fails the build, not production.
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:flyway_check;DB_CLOSE_DELAY=-1;MODE=PostgreSQL",
        "spring.flyway.enabled=true",
        "spring.jpa.hibernate.ddl-auto=validate"
})
@ActiveProfiles("test")
class FlywayMigrationIT {

    @Autowired UserRepository users;
    @Autowired ProviderRepository providers;
    @Autowired ServiceOfferingRepository services;
    @Autowired BookingRepository bookings;

    @Test
    void migrationMatchesTheEntities_andRowsCanBeWrittenAndRead() {
        User staff = new User("flyway-staff@example.com", "hash", "Staff");
        staff.setRole(Role.STAFF);
        staff = users.save(staff);
        User customer = users.save(new User("flyway-customer@example.com", "hash", "Customer"));

        Provider provider = new Provider(staff, "Dr Flyway", 10);
        provider.addWorkingHours(DayOfWeek.MONDAY, LocalTime.of(8, 0), LocalTime.of(12, 0));
        provider.addDayOff(LocalDate.of(2030, 1, 1), "New year");
        provider = providers.save(provider);

        ServiceOffering service = services.save(new ServiceOffering("Consultation", "desc", 30, 5000L));

        Instant start = Instant.now().plus(2, ChronoUnit.DAYS);
        Booking booking = bookings.save(new Booking(customer, provider, service, start, start.plus(Duration.ofMinutes(30))));

        assertThat(booking.getId()).isNotNull();
        Booking loaded = bookings.findWithDetails(booking.getId()).orElseThrow();
        assertThat(loaded.getVersion()).isNotNull();
        assertThat(loaded.getStatus()).isEqualTo(BookingStatus.PENDING);
        assertThat(users.findByEmailIgnoreCase("FLYWAY-CUSTOMER@example.com")).isPresent();
        assertThat(providers.existsByUserId(staff.getId())).isTrue();

        bookings.deleteAll();
        providers.deleteAll();
        services.deleteAll();
        users.deleteAll();
    }

    @Test
    void uniqueConstraint_blocksTwoLiveBookingsAtTheSameStart_butNotACancelledOne() {
        User staff = new User("flyway-staff2@example.com", "hash", "Staff");
        staff.setRole(Role.STAFF);
        staff = users.save(staff);
        User customer = users.save(new User("flyway-customer2@example.com", "hash", "Customer"));
        Provider provider = providers.save(new Provider(staff, "Dr Unique", 0));
        ServiceOffering service = services.save(new ServiceOffering("Check", "desc", 30, 0L));

        Instant start = Instant.now().plus(3, ChronoUnit.DAYS);
        Instant end = start.plus(Duration.ofMinutes(30));
        Booking first = bookings.saveAndFlush(new Booking(customer, provider, service, start, end));

        final Provider p = provider;
        final User c = customer;
        final ServiceOffering s = service;
        assertThatThrownBy(() -> bookings.saveAndFlush(new Booking(c, p, s, start, end)))
                .isInstanceOf(DataIntegrityViolationException.class);

        first.cancel();
        bookings.saveAndFlush(first);
        Booking second = bookings.saveAndFlush(new Booking(customer, provider, service, start, end));
        assertThat(second.getId()).isNotNull();

        bookings.deleteAll();
        providers.deleteAll();
        services.deleteAll();
        users.deleteAll();
    }
}
