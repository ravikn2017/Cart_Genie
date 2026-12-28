package com.cartgenie;

import com.cartgenie.config.AdminProperties;
import com.cartgenie.config.DotEnvLoader;
import com.cartgenie.config.JwtProperties;
import com.cartgenie.config.ManagerProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.security.servlet.UserDetailsServiceAutoConfiguration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

/**
 * Entry point for the CartGenie shop API.
 *
 * <p>Spring Boot's default user setup is excluded because
 * {@link com.cartgenie.service.CustomUserDetailsService CustomUserDetailsService} loads users from
 * the database.
 */
@SpringBootApplication(exclude = UserDetailsServiceAutoConfiguration.class)
@EnableConfigurationProperties({JwtProperties.class, AdminProperties.class, ManagerProperties.class})
public class CartGenieApplication {

    /**
     * Loads the optional {@code .env} files, then starts the application.
     *
     * @param args command-line arguments passed on to Spring Boot
     */
    public static void main(String[] args) {
        // Must run before Spring starts, so application.yml placeholders can read the loaded
        // values.
        DotEnvLoader.loadRepoRoot();
        SpringApplication.run(CartGenieApplication.class, args);
    }
}
