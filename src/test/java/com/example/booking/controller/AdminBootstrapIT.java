package com.example.booking.controller;

import com.example.booking.config.AdminBootstrap;
import com.example.booking.domain.Role;
import com.example.booking.domain.User;
import com.example.booking.support.IntegrationTestBase;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AdminBootstrapIT extends IntegrationTestBase {

    @Autowired PasswordEncoder encoder;

    @Test
    void createsTheFirstAdmin_once() {
        AdminBootstrap bootstrap = new AdminBootstrap(userRepository, encoder, " Boss@Example.com ", "long-enough-1");
        bootstrap.run(null);
        bootstrap.run(null);                                        // second start: nothing changes

        assertThat(userRepository.count()).isEqualTo(1);
        User admin = userRepository.findByEmailIgnoreCase("boss@example.com").orElseThrow();
        assertThat(admin.getRole()).isEqualTo(Role.ADMIN);
        assertThat(encoder.matches("long-enough-1", admin.getPassword())).isTrue();
    }

    @Test
    void doesNothing_whenNotConfigured() {
        new AdminBootstrap(userRepository, encoder, "", "").run(null);
        new AdminBootstrap(userRepository, encoder, "boss@example.com", "").run(null);
        assertThat(userRepository.count()).isZero();
    }

    @Test
    void refusesAWeakPassword() {
        AdminBootstrap bootstrap = new AdminBootstrap(userRepository, encoder, "boss@example.com", "short");
        assertThatThrownBy(() -> bootstrap.run(null)).isInstanceOf(IllegalStateException.class);
        assertThat(userRepository.count()).isZero();
    }

    @Test
    void doesNotTouchAnExistingUser() {
        saveUser("boss@example.com", Role.CUSTOMER);
        new AdminBootstrap(userRepository, encoder, "boss@example.com", "long-enough-1").run(null);
        assertThat(userRepository.findByEmailIgnoreCase("boss@example.com").orElseThrow().getRole())
                .isEqualTo(Role.CUSTOMER);
    }
}
