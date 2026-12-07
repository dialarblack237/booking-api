package com.example.booking.security;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtServiceTest {

    private static final String SECRET = "test-secret-that-is-at-least-32-bytes-long-for-hmac-sha256";

    private JwtService jwt;

    @BeforeEach
    void setUp() {
        jwt = new JwtService(new JwtProperties(SECRET, 3600));
    }

    @Test
    void token_roundTripsUserIdAndEmail() {
        String token = jwt.generateToken(42L, "a@example.com");
        assertThat(jwt.isTokenValid(token)).isTrue();
        assertThat(jwt.extractUserId(token)).isEqualTo(42L);
        assertThat(jwt.extractEmail(token)).isEqualTo("a@example.com");
    }

    @Test
    void garbageAndEmptyTokensAreInvalid() {
        assertThat(jwt.isTokenValid("not-a-jwt")).isFalse();
        assertThat(jwt.isTokenValid("")).isFalse();
    }

    @Test
    void expiredTokenIsInvalid() {
        JwtService shortLived = new JwtService(new JwtProperties(SECRET, -10));
        assertThat(shortLived.isTokenValid(shortLived.generateToken(1L, "a@example.com"))).isFalse();
    }

    @Test
    void tokenSignedWithAnotherSecretIsInvalid() {
        JwtService other = new JwtService(new JwtProperties("another-secret-that-is-also-at-least-32-bytes-long!!", 3600));
        assertThat(jwt.isTokenValid(other.generateToken(1L, "a@example.com"))).isFalse();
    }

    @Test
    void tokenWithSwappedPayloadIsInvalid() {
        String[] a = jwt.generateToken(1L, "a@example.com").split("\\.");
        String[] b = jwt.generateToken(2L, "b@example.com").split("\\.");
        String forged = a[0] + "." + b[1] + "." + a[2];   // payload of user 2, signature of user 1
        assertThat(jwt.isTokenValid(forged)).isFalse();
    }

    @Test
    void expirySecondsReturnsConfiguredValue() {
        assertThat(jwt.expirySeconds()).isEqualTo(3600);
    }

    @Test
    void missingOrShortSecretIsRejectedAtStartup() {
        assertThatThrownBy(() -> new JwtService(new JwtProperties(null, 60)))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new JwtService(new JwtProperties("  ", 60)))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new JwtService(new JwtProperties("${JWT_SECRET}", 60)))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new JwtService(new JwtProperties("too-short", 60)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("at least 32");
    }
}
