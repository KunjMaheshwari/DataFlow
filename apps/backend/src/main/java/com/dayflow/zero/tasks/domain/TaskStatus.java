package com.dayflow.zero.tasks.domain;

import com.dayflow.zero.common.DomainValidationException;
import java.util.Locale;

public enum TaskStatus {
    TODO,
    IN_PROGRESS,
    BLOCKED,
    COMPLETED,
    CANCELLED;

    public static TaskStatus parse(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new DomainValidationException("Invalid task status", "Task status must not be blank.");
        }
        try {
            return TaskStatus.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new DomainValidationException(
                    "Invalid task status",
                    "Status '" + raw + "' is not supported. Allowed: TODO, IN_PROGRESS, BLOCKED, COMPLETED, CANCELLED.");
        }
    }

    public boolean canTransitionTo(TaskStatus target) {
        if (this == target) return true;
        return switch (this) {
            case TODO -> target == IN_PROGRESS || target == BLOCKED || target == COMPLETED || target == CANCELLED;
            case IN_PROGRESS -> target == TODO || target == BLOCKED || target == COMPLETED || target == CANCELLED;
            case BLOCKED -> target == TODO || target == IN_PROGRESS || target == CANCELLED;
            case COMPLETED -> target == TODO; // Reopen
            case CANCELLED -> target == TODO; // Reopen
        };
    }
}
