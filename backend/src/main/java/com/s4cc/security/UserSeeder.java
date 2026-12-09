package com.s4cc.security;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Creates the initial accounts. Passwords come from environment variables when set; otherwise
 * documented demo passwords are used and a warning is logged on every start.
 */
@Component
@Order(0)
public class UserSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(UserSeeder.class);

    private final UserAccountRepository repo;
    private final PasswordEncoder encoder;

    @Value("${app.auth.admin-password:ChangeMe!2026}")
    private String adminPassword;

    @Value("${app.auth.demo-passwords:true}")
    private boolean demoPasswords;

    public UserSeeder(UserAccountRepository repo, PasswordEncoder encoder) {
        this.repo = repo;
        this.encoder = encoder;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (repo.count() > 0) return;

        repo.save(new UserAccount("admin", encoder.encode(adminPassword), "Programme Admin", "ADMIN"));
        if (demoPasswords) {
            repo.saveAll(List.of(
                    new UserAccount("architect", encoder.encode("Architect#2026"), "Solution Architect", "ARCHITECT"),
                    new UserAccount("developer", encoder.encode("Developer#2026"), "ABAP Developer", "DEVELOPER"),
                    new UserAccount("viewer", encoder.encode("Viewer#2026"), "Stakeholder (read-only)", "VIEWER")));
            log.warn("Seeded demo accounts with default passwords. Set APP_AUTH_DEMO_PASSWORDS=false and "
                    + "APP_AUTH_ADMIN_PASSWORD before any shared deployment.");
        }
    }
}
