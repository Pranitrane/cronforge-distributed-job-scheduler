package com.cronforge.scheduler.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Enables Spring scheduling unless explicitly disabled (e.g., in tests or API-only nodes).
 */
@Configuration
@EnableScheduling
@ConditionalOnProperty(
        name = "cronforge.scheduler.enabled",
        havingValue = "true",
        matchIfMissing = true
)
public class SchedulingConfig {
}
