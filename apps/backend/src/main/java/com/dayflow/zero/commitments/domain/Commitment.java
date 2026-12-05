package com.dayflow.zero.commitments.domain;

import com.dayflow.zero.common.DomainValidationException;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Locale;
import java.util.Set;

public record Commitment(
        String id,
        String title,
        String description,
        CommitmentType commitmentType,
        CommitmentStatus status,
        CommitmentStatus.EffectiveStatus effectiveStatus,
        String priority,
        BigDecimal amount,
        String currency,
        Instant dueAt,
        Instant startsAt,
        Instant endsAt,
        String sourceInboxItemId,
        String associatedTaskId,
        String notes,
        Instant completedAt,
        Instant archivedAt,
        Instant createdAt,
        Instant updatedAt
) {
    public static final int MAX_TITLE_LENGTH = 200;
    public static final Set<String> VALID_PRIORITIES = Set.of("LOW", "MEDIUM", "HIGH", "URGENT");

    public static String validateTitle(String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            throw new DomainValidationException("Invalid commitment title", "Commitment title must not be blank.");
        }
        String trimmed = raw.trim();
        if (trimmed.length() > MAX_TITLE_LENGTH) {
            throw new DomainValidationException("Title too long", "Title must be at most 200 characters.");
        }
        return trimmed;
    }

    public static String validatePriority(String raw) {
        if (raw == null || raw.isBlank()) return "MEDIUM";
        String up = raw.trim().toUpperCase(Locale.ROOT);
        if (!VALID_PRIORITIES.contains(up)) {
            throw new DomainValidationException("Invalid priority", "Priority must be LOW, MEDIUM, HIGH, or URGENT.");
        }
        return up;
    }

    public static String validateCurrency(BigDecimal amount, String rawCurrency) {
        if (amount != null && amount.compareTo(BigDecimal.ZERO) < 0) {
            throw new DomainValidationException("Invalid amount", "Commitment amount must be >= 0.");
        }
        if (rawCurrency == null || rawCurrency.isBlank()) {
            return amount != null ? "USD" : null;
        }
        String code = rawCurrency.trim().toUpperCase(Locale.ROOT);
        if (!code.matches("^[A-Z]{3}$")) {
            throw new DomainValidationException("Invalid currency", "Currency must be a 3-letter ISO-4217 code (e.g., USD, INR, EUR).");
        }
        return code;
    }

    public static void validateTimeRange(Instant startsAt, Instant endsAt) {
        if (startsAt != null && endsAt != null && endsAt.isBefore(startsAt)) {
            throw new DomainValidationException("Invalid time range", "End time must not be before start time.");
        }
    }

    public record CommitmentOverview(
            long total,
            long upcoming,
            long dueSoon,
            long overdue,
            long completed,
            long archived
    ) {}
}
