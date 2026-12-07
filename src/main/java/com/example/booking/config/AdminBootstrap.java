package com.example.booking.config;

import com.example.booking.domain.Role;
import com.example.booking.domain.User;
import com.example.booking.repository.UserRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.util.Locale;

/**
 * Creates the first ADMIN from ADMIN_EMAIL / ADMIN_PASSWORD when both are set and the user does
 * not exist yet. Without it nobody could ever become staff, because public sign-up only
 * creates CUSTOMERs. It does nothing when the variables are empty.
 */
@Component
public class AdminBootstrap implements ApplicationRunner {

    private final UserRepository users;
    private final PasswordEncoder encoder;
    private final String email;
    private final String password;

    public AdminBootstrap(UserRepository users,
                          PasswordEncoder encoder,
                          @Value("${app.bootstrap.admin-email:}") String email,
                          @Value("${app.bootstrap.admin-password:}") String password) {
        this.users = users;
        this.encoder = encoder;
        this.email = email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
        this.password = password == null ? "" : password;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (email.isBlank() || password.isBlank()) {
            return;
        }
        if (password.length() < 8) {
            throw new IllegalStateException("ADMIN_PASSWORD must be at least 8 characters");
        }
        if (users.existsByEmailIgnoreCase(email)) {
            return;
        }
        User admin = new User(email, encoder.encode(password), "Administrator");
        admin.setRole(Role.ADMIN);
        users.save(admin);
    }
}
