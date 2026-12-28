package com.cartgenie.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Settings under {@code app.manager} for the store manager created at startup.
 *
 * @param email login email
 * @param password plain-text password from configuration. Only its BCrypt hash is stored
 * @param name display name. A blank value falls back to a default
 */
@ConfigurationProperties(prefix = "app.manager")
public record ManagerProperties(
        String email,
        String password,
        String name
) {
}
