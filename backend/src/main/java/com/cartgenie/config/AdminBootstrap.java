package com.cartgenie.config;

import com.cartgenie.service.AuthService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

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

    @Override
    public void run(ApplicationArguments args) {
        authService.ensureLocalAdmin();
        authService.ensureLocalManager();
        log.info("Local admin is available at {}", adminProperties.email());
        log.info("Local store manager is available at {}", managerProperties.email());
    }
}
