package com.dayflow.zero.tasks.domain;

import com.dayflow.zero.common.DomainValidationException;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Locale;

public enum RecurrenceFrequency {
    DAILY,
    WEEKLY,
    MONTHLY,
    YEARLY;

    public static RecurrenceFrequency parse(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new DomainValidationException("Invalid recurrence frequency", "Frequency must be DAILY, WEEKLY, MONTHLY, or YEARLY.");
        }
        try {
            return RecurrenceFrequency.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new DomainValidationException(
                    "Invalid recurrence frequency",
                    "Frequency '" + raw + "' is not supported. Allowed: DAILY, WEEKLY, MONTHLY, YEARLY.");
        }
    }

    /**
     * Deterministically computes the next UTC occurrence respecting the user's IANA timezone,
     * DST transitions, month-end clamping (e.g., Jan 31 + 1 month -> Feb 28/29), and leap years.
     */
    public Instant nextOccurrence(Instant baseUtc, int interval, String timezone) {
        if (interval < 1 || interval > 365) {
            throw new DomainValidationException("Invalid recurrence interval", "Interval must be between 1 and 365.");
        }
        ZoneId zone;
        try {
            zone = ZoneId.of(timezone);
        } catch (Exception e) {
            throw new DomainValidationException("Invalid recurrence timezone", "Timezone must be a valid IANA ZoneId.");
        }
        ZonedDateTime zoned = baseUtc.atZone(zone);
        ZonedDateTime next = switch (this) {
            case DAILY -> zoned.plusDays(interval);
            case WEEKLY -> zoned.plusWeeks(interval);
            case MONTHLY -> zoned.plusMonths(interval);
            case YEARLY -> zoned.plusYears(interval);
        };
        return next.toInstant();
    }
}
