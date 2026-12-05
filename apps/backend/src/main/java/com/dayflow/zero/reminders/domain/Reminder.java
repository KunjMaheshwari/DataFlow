package com.dayflow.zero.reminders.domain;

import com.dayflow.zero.common.DomainValidationException;
import com.dayflow.zero.tasks.domain.RecurrenceFrequency;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;

public record Reminder(
        String id,
        String title,
        String message,
        ReminderSourceType sourceType,
        String sourceEntityId,
        Instant scheduledAt,
        String timezone,
        ScheduleKind scheduleKind,
        ReminderStatus status,
        ReminderStatus.EffectiveStatus effectiveStatus,
        DeliveryChannel deliveryChannel,
        RecurrenceFrequency repeatFrequency,
        int repeatInterval,
        boolean repeatActive,
        int attempts,
        int maxAttempts,
        Instant lastAttemptAt,
        String lastError,
        Instant deliveredAt,
        Instant dismissedAt,
        Instant snoozedUntil,
        Instant claimedAt,
        Instant createdAt,
        Instant updatedAt
) {
    public static final int MAX_TITLE_LENGTH = 200;
    public static final int MAX_MESSAGE_LENGTH = 1000;

    public static String validateTitle(String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            throw new DomainValidationException("Invalid reminder title", "Reminder title must not be blank.");
        }
        String trimmed = raw.trim();
        if (trimmed.length() > MAX_TITLE_LENGTH) {
            throw new DomainValidationException(
                    "Reminder title too long",
                    "Reminder title must be at most " + MAX_TITLE_LENGTH + " characters.");
        }
        return trimmed;
    }

    public static String validateMessage(String raw) {
        if (raw == null) return "";
        String trimmed = raw.trim();
        if (trimmed.length() > MAX_MESSAGE_LENGTH) {
            throw new DomainValidationException(
                    "Reminder message too long",
                    "Reminder message must be at most " + MAX_MESSAGE_LENGTH + " characters.");
        }
        return trimmed;
    }

    public static String validateTimezone(String raw) {
        if (raw == null || raw.isBlank()) {
            return "UTC";
        }
        try {
            ZoneId.of(raw.trim());
            return raw.trim();
        } catch (Exception e) {
            throw new DomainValidationException(
                    "Invalid timezone",
                    "Timezone '" + raw + "' is not a valid IANA timezone identifier.");
        }
    }

    public static int validateInterval(Integer raw) {
        int val = raw == null ? 1 : raw;
        if (val < 1 || val > 365) {
            throw new DomainValidationException(
                    "Invalid recurrence interval",
                    "Recurrence interval must be between 1 and 365.");
        }
        return val;
    }

    /**
     * Reuses Phase 6 RecurrenceFrequency semantics for deterministic next-occurrence
     * calculation with month-end clamping, leap-year safety, and DST wall-clock preservation.
     */
    public static Instant computeNextOccurrence(
            Instant baseInstant,
            RecurrenceFrequency frequency,
            int interval,
            String timezone) {
        ZoneId zone = ZoneId.of(validateTimezone(timezone));
        ZonedDateTime zdt = baseInstant.atZone(zone);
        ZonedDateTime next = switch (frequency) {
            case DAILY -> zdt.plusDays(interval);
            case WEEKLY -> zdt.plusWeeks(interval);
            case MONTHLY -> zdt.plusMonths(interval);
            case YEARLY -> zdt.plusYears(interval);
        };
        return next.toInstant();
    }
}
