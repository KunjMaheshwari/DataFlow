package com.dayflow.zero.tasks.domain;

import com.dayflow.zero.common.DomainValidationException;
import java.util.Locale;

public enum TaskPriority {
    LOW,
    MEDIUM,
    HIGH,
    URGENT;

    public static TaskPriority parse(String raw) {
        if (raw == null || raw.isBlank()) {
            return MEDIUM;
        }
        try {
            return TaskPriority.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new DomainValidationException(
                    "Invalid priority",
                    "Priority '" + raw + "' is not supported. Allowed: LOW, MEDIUM, HIGH, URGENT.");
        }
    }
}
