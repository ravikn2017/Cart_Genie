package com.cartgenie.config;

import com.cartgenie.service.AuthService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * Creates the local admin and store manager at startup when their emails are not registered yet.
 */
@Component
public class AdminBootstrap implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AdminBootstrap.class);

    private final AuthService authService;
    private final AdminProperties adminProperties;
    private final ManagerProperties managerProperties;

    public AdminBootstrap(
            AuthService authService,
            AdminProperties adminProperties,
            ManagerProperties managerProperties
    ) {
        this.authService = authService;
        this.adminProperties = adminProperties;
        this.managerProperties = managerProperties;
    }

    /**
     * Makes sure both staff users exist. Existing users are left unchanged.
     *
     * @param args startup arguments, not used
     * @throws IllegalStateException if a configured email or password is missing
     */
    @Override
    public void run(ApplicationArguments args) {
        authService.ensureLocalAdmin();
        authService.ensureLocalManager();
        log.info("Local admin is available at {}", adminProperties.email());
        log.info("Local store manager is available at {}", managerProperties.email());
    }
}
