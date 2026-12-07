package com.example.booking.service;

import com.example.booking.domain.Role;
import com.example.booking.domain.User;
import com.example.booking.dto.UserDtos.LoginRequest;
import com.example.booking.dto.UserDtos.RegisterRequest;
import com.example.booking.exception.EmailAlreadyUsedException;
import com.example.booking.exception.InvalidCredentialsException;
import com.example.booking.repository.UserRepository;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;

@Service
public class AuthService {

    private final UserRepository users;
    private final PasswordEncoder encoder;

    public AuthService(UserRepository users, PasswordEncoder encoder) {
        this.users = users;
        this.encoder = encoder;
    }

    /** Public registration always creates a CUSTOMER; staff roles are granted by an ADMIN. */
    @Transactional
    public User register(RegisterRequest req) {
        String email = req.email().trim().toLowerCase(Locale.ROOT);
        if (users.existsByEmailIgnoreCase(email)) {
            throw new EmailAlreadyUsedException("email already registered");
        }
        User u = new User(email, encoder.encode(req.password()), req.displayName().trim());
        u.setRole(Role.CUSTOMER);
        return users.save(u);
    }

    @Transactional(readOnly = true)
    public User login(LoginRequest req) {
        User u = users.findByEmailIgnoreCase(req.email().trim().toLowerCase(Locale.ROOT))
                .orElseThrow(InvalidCredentialsException::new);
        if (!encoder.matches(req.password(), u.getPassword())) {
            throw new InvalidCredentialsException();
        }
        return u;
    }
}
