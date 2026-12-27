package com.cartgenie.dto;

import com.cartgenie.entity.Role;
import com.cartgenie.entity.User;
import java.util.UUID;

public record UserResponse(
        UUID id,
        String email,
        String name,
        Role role
) {

    public static UserResponse from(User user) {
        return new UserResponse(user.getId(), user.getEmail(), user.getName(), user.getRole());
    }
}
