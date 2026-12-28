package com.cartgenie.dto;

import com.cartgenie.entity.Role;
import com.cartgenie.entity.User;
import java.util.UUID;

/**
 * A user's public profile. The password hash is never included.
 *
 * @param id user id
 * @param email login email
 * @param name display name
 * @param role user's role
 */
public record UserResponse(
        UUID id,
        String email,
        String name,
        Role role
) {

    /**
     * Builds the response from a user.
     *
     * @param user user to convert
     * @return the response, with the stored role
     */
    public static UserResponse from(User user) {
        return new UserResponse(user.getId(), user.getEmail(), user.getName(), user.getRole());
    }
}
