package com.dayflow.zero.common;

import java.time.Clock;
import java.util.UUID;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class TimeAndIdConfiguration {

    /**
     * Canonical UTC clock for all domain timestamps. Overridable in tests for deterministic time.
     */
    @Bean
    public Clock utcClock() {
        return Clock.systemUTC();
    }

    /**
     * Standard entity identifier generator (UUID v4 strings).
     */
    public static String newEntityId() {
        return UUID.randomUUID().toString();
    }

    public static void requireValidId(String id, String fieldName) {
        if (id == null || id.isBlank() || id.length() > 64 || !id.matches("^[a-zA-Z0-9_-]+$")) {
            throw new DomainValidationException(
                    "Invalid identifier",
                    "Field '" + fieldName + "' must be a valid non-blank identifier.");
        }
    }
}
