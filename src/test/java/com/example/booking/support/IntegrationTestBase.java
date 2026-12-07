package com.example.booking.support;

import com.example.booking.domain.Booking;
import com.example.booking.domain.Provider;
import com.example.booking.domain.Role;
import com.example.booking.domain.ServiceOffering;
import com.example.booking.domain.User;
import com.example.booking.repository.BookingRepository;
import com.example.booking.repository.ProviderRepository;
import com.example.booking.repository.ServiceOfferingRepository;
import com.example.booking.repository.UserRepository;
import com.example.booking.security.JwtService;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * Shared helpers for the integration tests. Each concrete test class carries its own
 * @SpringBootTest / @AutoConfigureMockMvc / @ActiveProfiles("test") annotations.
 */
public abstract class IntegrationTestBase {

    /** Business zone (default of app.booking.zone). */
    protected static final ZoneId ZONE = ZoneId.of("Africa/Douala");

    @Autowired protected MockMvc mvc;
    @Autowired protected UserRepository userRepository;
    @Autowired protected ProviderRepository providerRepository;
    @Autowired protected ServiceOfferingRepository serviceRepository;
    @Autowired protected BookingRepository bookingRepository;
    @Autowired protected JwtService jwtService;

    /** Wipes the tables in foreign-key order so every test starts empty. */
    @BeforeEach
    protected void cleanDatabase() {
        bookingRepository.deleteAll();
        providerRepository.deleteAll();
        serviceRepository.deleteAll();
        userRepository.deleteAll();
    }

    protected User saveUser(String email, Role role) {
        User u = new User(email, "$2a$10$dummyhashforintegrationtest0000000000000000000000000000000", "Test " + role);
        u.setRole(role);
        return userRepository.save(u);
    }

    protected ServiceOffering saveService(String name, int durationMinutes) {
        return serviceRepository.save(new ServiceOffering(name, "Description", durationMinutes, 5000L));
    }

    /** A provider linked to the given staff user, working 08:00-17:00 every day of the week. */
    protected Provider saveProvider(User staff, String displayName, int bufferMinutes) {
        Provider p = new Provider(staff, displayName, bufferMinutes);
        for (DayOfWeek d : DayOfWeek.values()) {
            p.addWorkingHours(d, LocalTime.of(8, 0), LocalTime.of(17, 0));
        }
        return providerRepository.save(p);
    }

    /** A saved PENDING booking lasting {@code minutes} (no validation: can be in the past). */
    protected Booking saveBooking(User customer, Provider provider, ServiceOffering service,
                                  Instant start, int minutes) {
        return bookingRepository.save(
                new Booking(customer, provider, service, start, start.plus(Duration.ofMinutes(minutes))));
    }

    /** A date in the business zone, {@code daysAhead} days from today. */
    protected LocalDate dateAhead(int daysAhead) {
        return LocalDate.now(ZONE).plusDays(daysAhead);
    }

    /** The instant of hour:minute (business zone) on the date {@code daysAhead} days from today. */
    protected Instant slot(int daysAhead, int hour, int minute) {
        return dateAhead(daysAhead).atTime(hour, minute).atZone(ZONE).toInstant();
    }

    /** Value for the Authorization header, using a real signed token. */
    protected String bearer(User user) {
        return "Bearer " + jwtService.generateToken(user.getId(), user.getEmail());
    }

    /** Registers through the API and returns the Authorization header value. */
    protected String registerAndBearer(String email) throws Exception {
        String body = mvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{ \"email\": \"" + email + "\", \"password\": \"s3cret-pass\", \"displayName\": \"Test\" }"))
                .andReturn().getResponse().getContentAsString();
        return "Bearer " + JsonPath.read(body, "$.accessToken");
    }

    protected String bookingJson(Long serviceId, Long providerId, Instant start) {
        return "{ \"serviceId\": " + serviceId + ", \"providerId\": " + providerId
                + ", \"startTime\": \"" + start + "\" }";
    }

    protected Long idOf(String json) {
        return ((Number) JsonPath.read(json, "$.id")).longValue();
    }
}
