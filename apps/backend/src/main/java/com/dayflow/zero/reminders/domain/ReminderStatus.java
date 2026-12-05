package com.dayflow.zero.reminders.domain;

import com.dayflow.zero.common.DomainValidationException;
import java.time.Instant;
import java.util.Locale;

public enum ReminderStatus {
    SCHEDULED,
    PROCESSING,
    DELIVERED,
    DISMISSED,
    SNOOZED,
    FAILED,
    CANCELLED;

    public enum EffectiveStatus {
        SCHEDULED,
        DUE,
        PROCESSING,
        DELIVERED,
        DISMISSED,
        SNOOZED,
        FAILED,
        CANCELLED
    }

    public EffectiveStatus deriveEffective(Instant scheduledAt, Instant snoozedUntil, Instant now) {
        if (this == SCHEDULED && scheduledAt != null && !scheduledAt.isAfter(now)) {
            return EffectiveStatus.DUE;
        }
        if (this == SNOOZED && snoozedUntil != null && !snoozedUntil.isAfter(now)) {
            return EffectiveStatus.DUE;
        }
        return EffectiveStatus.valueOf(this.name());
    }

    public boolean isTerminal() {
        return this == DISMISSED || this == CANCELLED;
    }

    public static ReminderStatus parse(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new DomainValidationException("Invalid reminder status", "Reminder status must not be blank.");
        }
        try {
            return ReminderStatus.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new DomainValidationException(
                    "Invalid reminder status",
                    "Reminder status '" + raw + "' is not supported.");
        }
    }
}
