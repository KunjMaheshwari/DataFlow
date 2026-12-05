package com.dayflow.zero.commitments.domain;

import com.dayflow.zero.common.DomainValidationException;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;

/**
 * Persisted commitment status: UPCOMING, COMPLETED, CANCELLED, ARCHIVED.
 * DUE and OVERDUE are derived deterministically from persistedStatus + dueAt vs Clock.instant(),
 * guaranteeing status consistency across time without stale background jobs.
 */
public enum CommitmentStatus {
    UPCOMING,
    COMPLETED,
    CANCELLED,
    ARCHIVED;

    public enum EffectiveStatus {
        UPCOMING,
        DUE,
        OVERDUE,
        COMPLETED,
        CANCELLED,
        ARCHIVED
    }

    public static CommitmentStatus parse(String raw) {
        if (raw == null || raw.isBlank()) {
            return UPCOMING;
        }
        try {
            return CommitmentStatus.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new DomainValidationException(
                    "Invalid commitment status",
                    "Status '" + raw + "' is not supported.");
        }
    }

    public EffectiveStatus deriveEffective(Instant dueAt, Instant now) {
        return switch (this) {
            case COMPLETED -> EffectiveStatus.COMPLETED;
            case CANCELLED -> EffectiveStatus.CANCELLED;
            case ARCHIVED -> EffectiveStatus.ARCHIVED;
            case UPCOMING -> {
                if (dueAt == null) yield EffectiveStatus.UPCOMING;
                if (dueAt.isBefore(now)) yield EffectiveStatus.OVERDUE;
                if (!dueAt.isAfter(now.plus(Duration.ofHours(24)))) yield EffectiveStatus.DUE;
                yield EffectiveStatus.UPCOMING;
            }
        };
    }
}
