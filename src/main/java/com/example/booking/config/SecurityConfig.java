package com.example.booking.config;

import com.example.booking.security.JwtAuthFilter;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

@Configuration
public class SecurityConfig {

    @Bean
    public AuthenticationEntryPoint authenticationEntryPoint() {
        return (request, response, authException) ->
                response.sendError(HttpServletResponse.SC_UNAUTHORIZED, "Unauthorized");
    }

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http, JwtAuthFilter jwtAuthFilter) throws Exception {
        http
                .csrf(csrf -> csrf.disable())
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .exceptionHandling(ex -> ex.authenticationEntryPoint(authenticationEntryPoint()))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/api/v1/auth/**").permitAll()
                        .requestMatchers("/actuator/health").permitAll()
                        .requestMatchers("/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html").permitAll()
                        // public, read-only browsing: services, providers, availability
                        .requestMatchers(HttpMethod.GET, "/api/v1/services", "/api/v1/services/*").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/providers", "/api/v1/providers/*").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/availability").permitAll()
                        // service catalogue changes: staff and admin
                        .requestMatchers(HttpMethod.POST, "/api/v1/services").hasAnyRole("STAFF", "ADMIN")
                        .requestMatchers(HttpMethod.PUT, "/api/v1/services/*").hasAnyRole("STAFF", "ADMIN")
                        .requestMatchers(HttpMethod.DELETE, "/api/v1/services/*").hasAnyRole("STAFF", "ADMIN")
                        // providers: create/edit by admin; hours and days off by staff (own) or admin
                        .requestMatchers(HttpMethod.POST, "/api/v1/providers").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.PUT, "/api/v1/providers/*").hasRole("ADMIN")
                        .requestMatchers("/api/v1/providers/*/working-hours").hasAnyRole("STAFF", "ADMIN")
                        .requestMatchers("/api/v1/providers/*/days-off", "/api/v1/providers/*/days-off/*").hasAnyRole("STAFF", "ADMIN")
                        .requestMatchers(HttpMethod.GET, "/api/v1/providers/*/agenda").hasAnyRole("STAFF", "ADMIN")
                        // booking lifecycle steps done by the clinic ("/cancel" stays open to signed-in users)
                        .requestMatchers(HttpMethod.POST, "/api/v1/bookings/*/confirm",
                                "/api/v1/bookings/*/complete", "/api/v1/bookings/*/no-show").hasAnyRole("STAFF", "ADMIN")
                        // role management: admin only
                        .requestMatchers(HttpMethod.PATCH, "/api/v1/users/*/role").hasRole("ADMIN")
                        .anyRequest().authenticated()
                )
                .addFilterBefore(jwtAuthFilter, UsernamePasswordAuthenticationFilter.class);
        return http.build();
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}
