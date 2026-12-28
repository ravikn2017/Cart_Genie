package com.cartgenie.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Signup details. There is no role field, because every signup becomes a customer.
 *
 * @param email email to register. Stored in lowercase
 * @param password raw password, 8 to 72 characters. BCrypt uses at most 72 bytes
 * @param name display name
 */
public record RegisterRequest(
        @NotBlank(message = "Email is required")
        @Email(message = "Email is invalid")
        @Size(max = 255, message = "Email is too long")
        String email,
        @NotBlank(message = "Password is required")
        @Size(min = 8, max = 72, message = "Password must be 8 to 72 characters")
        String password,
        @NotBlank(message = "Name is required")
        @Size(max = 255, message = "Name is too long")
        String name
) {
}
