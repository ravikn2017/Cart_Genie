package com.cartgenie.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Turns the audit delete trigger off or on after Flyway, from {@code AUDIT_DELETE_ALLOWED}.
 *
 * <p>The trigger state lives in the database, so this runs both ways on every start. Updates stay
 * refused either way.
 */
@Component
@Order(0)
public class AuditDeleteConfigurer implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AuditDeleteConfigurer.class);

    private final JdbcTemplate jdbcTemplate;
    private final boolean deleteAllowed;

    public AuditDeleteConfigurer(
            JdbcTemplate jdbcTemplate,
            @Value("${app.audit.delete-allowed:false}") boolean deleteAllowed
    ) {
        this.jdbcTemplate = jdbcTemplate;
        this.deleteAllowed = deleteAllowed;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (deleteAllowed) {
            jdbcTemplate.execute("ALTER TABLE audit_logs DISABLE TRIGGER audit_logs_no_delete");
            log.warn("AUDIT_DELETE_ALLOWED is true. Audit row deletes are allowed on this machine.");
            return;
        }
        jdbcTemplate.execute("ALTER TABLE audit_logs ENABLE TRIGGER audit_logs_no_delete");
    }
}
