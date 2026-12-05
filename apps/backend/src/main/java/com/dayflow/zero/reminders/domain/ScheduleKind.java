package com.dayflow.zero.reminders.domain;

import com.dayflow.zero.common.DomainValidationException;
import java.util.Locale;

/**
 * Distinguishes how a reminder timestamp behaves across timezone and DST changes:
 * - FIXED_INSTANT : exact UTC instant (e.g., meeting at 15:00Z).
 * - WALL_CLOCK    : local wall-clock intent in the reminder's IANA timezone (e.g., 09:00 every day).
 * - DATE_ONLY     : deadline date reminder anchored to a local date in the user's timezone.
 */
public enum ScheduleKind {
    FIXED_INSTANT,
    WALL_CLOCK,
    DATE_ONLY;

    public static ScheduleKind parse(String raw) {
        if (raw == null || raw.isBlank()) {
            return FIXED_INSTANT;
        }
        try {
            return ScheduleKind.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new DomainValidationException(
                    "Invalid schedule kind",
                    "Schedule kind '" + raw + "' is not supported.");
        }
    }
}
