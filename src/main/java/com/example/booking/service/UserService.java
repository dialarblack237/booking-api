package com.example.booking.service;

import com.example.booking.domain.Role;
import com.example.booking.domain.User;
import com.example.booking.dto.UserDtos.UserResponse;
import com.example.booking.exception.ConflictException;
import com.example.booking.exception.ResourceNotFoundException;
import com.example.booking.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UserService {

    private final UserRepository users;

    public UserService(UserRepository users) {
        this.users = users;
    }

    /** An admin cannot change their own role: that could leave the system with no admin. */
    @Transactional
    public UserResponse changeRole(Long targetId, Role role, User caller) {
        User target = users.findById(targetId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
        if (target.getId().equals(caller.getId())) {
            throw new ConflictException("you cannot change your own role");
        }
        target.setRole(role);
        return UserResponse.of(users.save(target));
    }
}
