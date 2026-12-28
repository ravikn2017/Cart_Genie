package com.cartgenie.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Settings under {@code app.jwt} for signing and expiring tokens.
 *
 * @param secret HMAC signing secret. The Python agent signs its AGENT tokens with the same value
 * @param accessTokenExpirationMinutes lifetime of an access token in minutes
 * @param refreshTokenExpirationDays lifetime of a refresh token in days
 */
@ConfigurationProperties(prefix = "app.jwt")
public record JwtProperties(
        String secret,
        long accessTokenExpirationMinutes,
        long refreshTokenExpirationDays
) {
}
