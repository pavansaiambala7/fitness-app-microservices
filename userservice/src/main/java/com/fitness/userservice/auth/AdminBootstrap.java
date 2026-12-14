package com.fitness.userservice.auth;

import com.fitness.userservice.model.User;
import com.fitness.userservice.model.UserRole;
import com.fitness.userservice.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.UUID;

/**
 * Creates or promotes the first administrator at startup, from environment variables.
 *
 * <p>Admin credentials in a migration would be committed to Git and identical in every
 * environment. Here they exist only where {@code FITNESS_ADMIN_EMAIL} and
 * {@code FITNESS_ADMIN_PASSWORD} are set; without them nothing happens.
 */
@Component
public class AdminBootstrap implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AdminBootstrap.class);

    private final Properties properties;
    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final TransactionTemplate transaction;

    public AdminBootstrap(Properties properties, UserRepository users, PasswordEncoder passwordEncoder,
                          TransactionTemplate transaction) {
        this.properties = properties;
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.transaction = transaction;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (properties.adminEmail() == null || properties.adminEmail().isBlank()) {
            return;
        }
        String email = AuthService.normalise(properties.adminEmail());
        transaction.executeWithoutResult(status -> users.findByEmail(email).ifPresentOrElse(
                existing -> {
                    if (existing.getRole() != UserRole.ADMIN) {
                        existing.promoteTo(UserRole.ADMIN); // dirty checking writes the UPDATE
                        log.info("Promoted {} to ADMIN", existing.getId());
                    }
                },
                () -> {
                    if (properties.adminPassword() == null || properties.adminPassword().length() < 12) {
                        log.warn("FITNESS_ADMIN_PASSWORD missing or shorter than 12 characters; no admin created");
                        return;
                    }
                    User admin = new User(UUID.randomUUID().toString(), email,
                            passwordEncoder.encode(properties.adminPassword()), "Admin", null);
                    admin.promoteTo(UserRole.ADMIN);
                    users.save(admin);
                    log.info("Created administrator {}", admin.getId());
                }));
    }

    /** {@code fitness.bootstrap.*}, bound through the constructor. */
    @ConfigurationProperties("fitness.bootstrap")
    public record Properties(String adminEmail, String adminPassword) {
    }
}
