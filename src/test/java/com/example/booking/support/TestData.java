package com.example.booking.support;

import com.example.booking.domain.Booking;
import com.example.booking.domain.Provider;
import com.example.booking.domain.Role;
import com.example.booking.domain.ServiceOffering;
import com.example.booking.domain.User;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Duration;
import java.time.Instant;

/** Small builders for unit tests (no database): they set the generated id by reflection. */
public final class TestData {

    private TestData() {}

    public static User user(Long id, String email, Role role) {
        User u = new User(email, "hash", "Test User");
        u.setRole(role);
        ReflectionTestUtils.setField(u, "id", id);
        return u;
    }

    public static Provider provider(Long id, User staffUser, String displayName, int bufferMinutes) {
        Provider p = new Provider(staffUser, displayName, bufferMinutes);
        ReflectionTestUtils.setField(p, "id", id);
        return p;
    }

    public static ServiceOffering service(Long id, String name, int durationMinutes) {
        ServiceOffering s = new ServiceOffering(name, "Description", durationMinutes, 5000L);
        ReflectionTestUtils.setField(s, "id", id);
        return s;
    }

    /** A PENDING booking lasting {@code minutes} from {@code start}. */
    public static Booking booking(Long id, User customer, Provider provider, ServiceOffering service,
                                  Instant start, int minutes) {
        Booking b = new Booking(customer, provider, service, start, start.plus(Duration.ofMinutes(minutes)));
        ReflectionTestUtils.setField(b, "id", id);
        return b;
    }
}
