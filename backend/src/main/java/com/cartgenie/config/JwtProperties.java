package com.cartgenie.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Settings under {@code app.jwt} for signing and expiring tokens.
 *
 * @param privateKeyPath full path to the PKCS#8 private key. Java signs with this file
 * @param publicKeyPath full path to the X.509 public key. Java checks tokens with this file
 * @param accessTokenExpirationMinutes lifetime of an access token in minutes
 * @param refreshTokenExpirationDays lifetime of a refresh token in days
 */
@ConfigurationProperties(prefix = "app.jwt")
public record JwtProperties(
        String privateKeyPath,
        String publicKeyPath,
        long accessTokenExpirationMinutes,
        long refreshTokenExpirationDays
) {
}
