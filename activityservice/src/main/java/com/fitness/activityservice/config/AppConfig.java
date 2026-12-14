package com.fitness.activityservice.config;

import com.fitness.activityservice.client.UserProfileClient;
import com.fitness.activityservice.outbox.OutboxRelay;
import com.fitness.common.autoconfigure.ServiceClientAutoConfiguration.ServiceClientFactory;
import com.fitness.common.concurrency.ContextCopyingTaskDecorator;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaAuditing;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Duration;
import java.util.concurrent.ThreadPoolExecutor;

/**
 * Infrastructure beans. Kept off the application class so web-slice tests, which load no
 * JPA, scheduling or caching, are not forced to.
 */
@Configuration
@EnableJpaAuditing
@EnableCaching
@EnableScheduling
@EnableConfigurationProperties(OutboxRelay.Properties.class)
public class AppConfig {

    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    public TransactionTemplate transactionTemplate(PlatformTransactionManager transactionManager) {
        return new TransactionTemplate(transactionManager);
    }

    /**
     * The pool the stats queries fan out on.
     *
     * <ul>
     *   <li><b>Bounded</b> - at most 16 threads and 200 queued tasks. An unbounded pool
     *       (like {@code Executors.newCachedThreadPool}) turns a traffic spike into
     *       thousands of threads and an exhausted connection pool.</li>
     *   <li><b>CallerRunsPolicy</b> - when saturated, the submitting request thread runs
     *       the task itself. That slows the caller down (natural back-pressure) instead of
     *       throwing {@code RejectedExecutionException}.</li>
     *   <li><b>Task decorator</b> - copies the MDC and security context onto the worker
     *       thread so its log lines keep the request id.</li>
     * </ul>
     */
    @Bean(name = "statsExecutor")
    public ThreadPoolTaskExecutor statsExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(8);
        executor.setMaxPoolSize(16);
        executor.setQueueCapacity(200);
        executor.setThreadNamePrefix("stats-");
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.CallerRunsPolicy());
        executor.setTaskDecorator(new ContextCopyingTaskDecorator());
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(10);
        return executor;
    }

    /** Timeouts, a service token and a circuit breaker all come from the shared factory. */
    @Bean
    public UserProfileClient userProfileClient(ServiceClientFactory clients, Clock clock) {
        return new UserProfileClient(clients.create("USER-SERVICE"), clock, Duration.ofSeconds(60));
    }
}
