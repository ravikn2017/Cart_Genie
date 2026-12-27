package com.cartgenie.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.manager")
public record ManagerProperties(
        String email,
        String password,
        String name
) {
}
