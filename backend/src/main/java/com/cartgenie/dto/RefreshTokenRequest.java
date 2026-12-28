package com.cartgenie.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * Refresh token sent to refresh or logout.
 *
 * @param refreshToken raw refresh token
 */
public record RefreshTokenRequest(
        @NotBlank(message = "Refresh token is required")
        String refreshToken
) {
}
