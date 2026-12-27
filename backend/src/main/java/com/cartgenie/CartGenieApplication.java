package com.cartgenie;

import com.cartgenie.config.AdminProperties;
import com.cartgenie.config.DotEnvLoader;
import com.cartgenie.config.JwtProperties;
import com.cartgenie.config.ManagerProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.security.servlet.UserDetailsServiceAutoConfiguration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

@SpringBootApplication(exclude = UserDetailsServiceAutoConfiguration.class)
@EnableConfigurationProperties({JwtProperties.class, AdminProperties.class, ManagerProperties.class})
public class CartGenieApplication {

    public static void main(String[] args) {
        DotEnvLoader.loadRepoRoot();
        SpringApplication.run(CartGenieApplication.class, args);
    }
}
