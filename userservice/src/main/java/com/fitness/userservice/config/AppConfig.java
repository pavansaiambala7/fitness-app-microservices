package com.fitness.userservice.config;

import com.fitness.userservice.auth.AdminBootstrap;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaAuditing;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;

/**
 * Infrastructure beans.
 *
 * <p>{@code @EnableJpaAuditing} lives here, not on the application class. Annotations on
 * the {@code @SpringBootApplication} class are applied by every test slice, and a
 * {@code @WebMvcTest} has no JPA infrastructure - the slice would fail to start with
 * "JPA metamodel must not be empty". A separate {@code @Configuration} is not picked up by
 * the web slice.
 */
@Configuration
@EnableJpaAuditing
@EnableConfigurationProperties(AdminBootstrap.Properties.class)
public class AppConfig {

    /**
     * Injecting a {@link Clock} instead of calling {@code Instant.now()} directly lets tests
     * fix "now" - age calculations and timestamps become deterministic.
     */
    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }

    /**
     * Cost factor 12: 2^12 key-expansion rounds, roughly 200-300 ms per hash on a server core.
     * Slow enough to make offline guessing expensive, fast enough for a login. Raise it as
     * hardware gets faster; existing hashes keep their own cost and still verify.
     */
    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder(12);
    }

    @Bean
    public TransactionTemplate transactionTemplate(PlatformTransactionManager transactionManager) {
        return new TransactionTemplate(transactionManager);
    }
}
