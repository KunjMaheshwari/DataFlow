package com.dayflow.zero.reminders.domain;

import com.dayflow.zero.common.DomainValidationException;
import java.util.Locale;

public enum ReminderSourceType {
    TASK,
    TASK_DEADLINE,
    COMMITMENT,
    CALENDAR_EVENT,
    CUSTOM;

    public static ReminderSourceType parse(String raw) {
        if (raw == null || raw.isBlank()) {
            return CUSTOM;
        }
        try {
            return ReminderSourceType.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new DomainValidationException(
                    "Invalid reminder source type",
                    "Reminder source type '" + raw + "' is not supported.");
        }
    }
}
