package com.dayflow.zero.calendar.domain;

import com.dayflow.zero.common.DomainValidationException;
import java.util.Locale;

public enum CalendarEventCategory {
    TASK,
    TASK_DEADLINE,
    COMMITMENT,
    APPOINTMENT,
    INTERVIEW,
    REMINDER,
    PERSONAL_EVENT;

    public static CalendarEventCategory parse(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new DomainValidationException(
                    "Invalid calendar category",
                    "Calendar event category must not be blank.");
        }
        try {
            return CalendarEventCategory.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new DomainValidationException(
                    "Invalid calendar category",
                    "Calendar event category '" + raw + "' is not supported.");
        }
    }
}
