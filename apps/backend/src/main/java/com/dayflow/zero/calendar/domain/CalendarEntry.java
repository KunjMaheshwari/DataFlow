package com.dayflow.zero.calendar.domain;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Unified read-model projection combining tasks, task deadlines, personal commitments,
 * appointments, interviews, and independent personal calendar events without duplicating records.
 */
public record CalendarEntry(
        String id,
        String sourceType,
        String sourceEntityId,
        CalendarEventCategory category,
        String title,
        String description,
        Instant startsAt,
        Instant endsAt,
        boolean allDay,
        boolean dateOnly,
        boolean completed,
        String status,
        String priority,
        String location,
        String color,
        BigDecimal amount,
        String currency
) {}
