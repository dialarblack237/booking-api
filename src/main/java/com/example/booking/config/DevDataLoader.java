package com.example.booking.config;

import com.example.booking.domain.Provider;
import com.example.booking.domain.Role;
import com.example.booking.domain.ServiceOffering;
import com.example.booking.domain.User;
import com.example.booking.repository.ProviderRepository;
import com.example.booking.repository.ServiceOfferingRepository;
import com.example.booking.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;

/**
 * Loads FICTIONAL sample data into an empty dev database (only when app.dev-data.enabled=true):
 * an imaginary small clinic with two providers. Every account uses the password "dev-password"
 * and an example.com address. Never enable this in production.
 */
@Component
@ConditionalOnProperty(name = "app.dev-data.enabled", havingValue = "true")
public class DevDataLoader implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DevDataLoader.class);
    static final String DEV_PASSWORD = "dev-password";

    private final UserRepository users;
    private final ServiceOfferingRepository services;
    private final ProviderRepository providers;
    private final PasswordEncoder encoder;
    private final BookingProperties props;

    public DevDataLoader(UserRepository users,
                         ServiceOfferingRepository services,
                         ProviderRepository providers,
                         PasswordEncoder encoder,
                         BookingProperties props) {
        this.users = users;
        this.services = services;
        this.providers = providers;
        this.encoder = encoder;
        this.props = props;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (services.count() > 0 || providers.count() > 0) {
            return;
        }
        user("admin@example.com", "Fictional Admin", Role.ADMIN);
        user("customer@example.com", "Fictional Customer", Role.CUSTOMER);
        User staffA = user("staff1@example.com", "Dr. Fictional Alpha", Role.STAFF);
        User staffB = user("staff2@example.com", "Dr. Fictional Beta", Role.STAFF);

        services.save(new ServiceOffering("General consultation", "Fictional 30-minute check-up", 30, 1500000));
        services.save(new ServiceOffering("Follow-up visit", "Fictional short follow-up", 15, 800000));
        services.save(new ServiceOffering("Extended session", "Fictional 60-minute session", 60, 3000000));

        Provider alpha = new Provider(staffA, "Dr. Fictional Alpha (Clinique Exemple)", 10);
        weekdays(alpha);
        alpha.addDayOff(LocalDate.now(ZoneId.of(props.zone())).plusDays(7), "Fictional training day");
        providers.save(alpha);

        Provider beta = new Provider(staffB, "Dr. Fictional Beta (Clinique Exemple)", 0);
        weekdays(beta);
        providers.save(beta);

        log.info("Loaded FICTIONAL dev data. Accounts: admin@example.com, staff1@example.com, "
                + "staff2@example.com, customer@example.com (password: {})", DEV_PASSWORD);
    }

    private User user(String email, String name, Role role) {
        User u = new User(email, encoder.encode(DEV_PASSWORD), name);
        u.setRole(role);
        return users.save(u);
    }

    private static void weekdays(Provider p) {
        for (DayOfWeek d : new DayOfWeek[]{DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY,
                DayOfWeek.THURSDAY, DayOfWeek.FRIDAY}) {
            p.addWorkingHours(d, LocalTime.of(9, 0), LocalTime.of(12, 0));
            p.addWorkingHours(d, LocalTime.of(14, 0), LocalTime.of(17, 30));
        }
        p.addWorkingHours(DayOfWeek.SATURDAY, LocalTime.of(9, 0), LocalTime.of(12, 0));
    }
}
