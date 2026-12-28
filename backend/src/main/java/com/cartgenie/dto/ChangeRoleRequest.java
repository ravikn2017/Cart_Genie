package com.cartgenie.dto;

import com.cartgenie.entity.Role;
import jakarta.validation.constraints.NotNull;

/**
 * Request to change a user's role.
 *
 * @param role new role. {@code AGENT} is refused by the service
 */
public record ChangeRoleRequest(
        @NotNull(message = "Role is required")
        Role role
) {
}
