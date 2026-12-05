package com.dayflow.zero.calendar.domain;

import com.dayflow.zero.common.DomainValidationException;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;

/**
 * Independently managed personal calendar event persisted in calendar_events.
 */
public record CalendarEvent(
        String id,
        String title,
        String description,
        Instant startsAt,
        Instant endsAt,
        boolean allDay,
        String timezone,
        String location,
        String category,
        String color,
        Instant createdAt,
        Instant updatedAt
) {
    public static final int MAX_TITLE_LENGTH = 200;
    public static final int MAX_DESCRIPTION_LENGTH = 4000;
    public static final int MAX_LOCATION_LENGTH = 200;
    public static final Duration MAX_DURATION = Duration.ofDays(366);

    public static String validateTitle(String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            throw new DomainValidationException("Invalid event title", "Calendar event title must not be blank.");
        }
        String trimmed = raw.trim();
        if (trimmed.length() > MAX_TITLE_LENGTH) {
            throw new DomainValidationException(
                    "Event title too long",
                    "Calendar event title must be at most " + MAX_TITLE_LENGTH + " characters.");
        }
        return trimmed;
    }

    public static String validateDescription(String raw) {
        if (raw == null) return "";
        String trimmed = raw.trim();
        if (trimmed.length() > MAX_DESCRIPTION_LENGTH) {
            throw new DomainValidationException(
                    "Event description too long",
                    "Calendar event description must be at most " + MAX_DESCRIPTION_LENGTH + " characters.");
        }
        return trimmed;
    }

    public static String validateLocation(String raw) {
        if (raw == null) return "";
        String trimmed = raw.trim();
        if (trimmed.length() > MAX_LOCATION_LENGTH) {
            throw new DomainValidationException(
                    "Event location too long",
                    "Calendar event location must be at most " + MAX_LOCATION_LENGTH + " characters.");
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

    public static void validateRange(Instant startsAt, Instant endsAt, boolean allDay) {
        if (startsAt == null || endsAt == null) {
            throw new DomainValidationException(
                    "Missing event dates",
                    "Calendar events require both startsAt and endsAt timestamps.");
        }
        if (endsAt.isBefore(startsAt)) {
            throw new DomainValidationException(
                    "Invalid event time range",
                    "Event end time must be on or after start time.");
        }
        if (!allDay && endsAt.equals(startsAt)) {
            throw new DomainValidationException(
                    "Invalid event duration",
                    "Timed calendar events must have a positive duration.");
        }
        if (Duration.between(startsAt, endsAt).compareTo(MAX_DURATION) > 0) {
            throw new DomainValidationException(
                    "Event duration too long",
                    "Calendar event duration cannot exceed 366 days.");
        }
    }
}
