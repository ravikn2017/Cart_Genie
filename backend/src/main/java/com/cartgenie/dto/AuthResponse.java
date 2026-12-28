package com.cartgenie.dto;

/**
 * Tokens and profile returned by register, login and refresh.
 *
 * @param accessToken signed JWT for the bearer header
 * @param refreshToken raw refresh token. It works once and cannot be read again later
 * @param user the signed-in user
 */
public record AuthResponse(
        String accessToken,
        String refreshToken,
        UserResponse user
) {
}
