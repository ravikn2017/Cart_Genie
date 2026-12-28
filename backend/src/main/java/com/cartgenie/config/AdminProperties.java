package com.cartgenie.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Settings under {@code app.admin} for the admin created at startup.
 *
 * @param email login email
 * @param password plain-text password from configuration. Only its BCrypt hash is stored
 * @param name display name. A blank value falls back to a default
 */
@ConfigurationProperties(prefix = "app.admin")
public record AdminProperties(
        String email,
        String password,
        String name
) {
}
