package com.dayflow.zero.personaladmin.domain;

import com.dayflow.zero.common.DomainValidationException;
import com.dayflow.zero.tasks.domain.RecurrenceFrequency;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Locale;

/**
 * Supported billing/renewal frequencies for Personal Admin obligations.
 * Delegates date progression directly to Phase 6's {@link RecurrenceFrequency#nextOccurrence}
 * to guarantee consistent month-end clamping, leap year handling, and timezone boundaries
 * without introducing a second recurrence engine.
 */
public enum BillingFrequency {
    WEEKLY,
    MONTHLY,
    QUARTERLY,
    HALF_YEARLY,
    YEARLY,
    CUSTOM;

    public static final int MIN_CUSTOM_DAYS = 1;
    public static final int MAX_CUSTOM_DAYS = 3650;

    public static BillingFrequency parse(String raw) {
        if (raw == null || raw.isBlank()) {
            return MONTHLY;
        }
        try {
            return BillingFrequency.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new DomainValidationException(
                    "Invalid billing frequency",
                    "Billing frequency '" + raw + "' is not supported. Allowed: WEEKLY, MONTHLY, QUARTERLY, HALF_YEARLY, YEARLY, CUSTOM.");
        }
    }

    public Integer validateCustomInterval(Integer customIntervalDays) {
        if (this == CUSTOM) {
            if (customIntervalDays == null || customIntervalDays < MIN_CUSTOM_DAYS || customIntervalDays > MAX_CUSTOM_DAYS) {
                throw new DomainValidationException(
                        "Invalid custom interval",
                        "CUSTOM billing frequency requires customIntervalDays between "
                                + MIN_CUSTOM_DAYS + " and " + MAX_CUSTOM_DAYS + ".");
            }
            return customIntervalDays;
        }
        return null;
    }

    /**
     * Computes the next due/renewal LocalDate in the user's IANA timezone by delegating
     * to Phase 6's {@link RecurrenceFrequency#nextOccurrence}.
     * Uses noon (12:00) local time as the anchor to avoid DST midnight ambiguity.
     */
    public LocalDate nextDate(LocalDate currentDate, Integer customIntervalDays, String timezone) {
        if (currentDate == null) {
            throw new DomainValidationException("Missing date", "A base date is required to compute the next occurrence.");
        }
        ZoneId zone;
        try {
            zone = ZoneId.of(timezone != null && !timezone.isBlank() ? timezone : "UTC");
        } catch (Exception e) {
            throw new DomainValidationException("Invalid timezone", "Timezone must be a valid IANA ZoneId.");
        }
        Instant anchor = currentDate.atTime(LocalTime.NOON).atZone(zone).toInstant();
        Instant nextInstant = switch (this) {
            case WEEKLY -> RecurrenceFrequency.WEEKLY.nextOccurrence(anchor, 1, zone.getId());
            case MONTHLY -> RecurrenceFrequency.MONTHLY.nextOccurrence(anchor, 1, zone.getId());
            case QUARTERLY -> RecurrenceFrequency.MONTHLY.nextOccurrence(anchor, 3, zone.getId());
            case HALF_YEARLY -> RecurrenceFrequency.MONTHLY.nextOccurrence(anchor, 6, zone.getId());
            case YEARLY -> RecurrenceFrequency.YEARLY.nextOccurrence(anchor, 1, zone.getId());
            case CUSTOM -> {
                int days = validateCustomInterval(customIntervalDays);
                if (days <= 365) {
                    yield RecurrenceFrequency.DAILY.nextOccurrence(anchor, days, zone.getId());
                }
                // Step in chunks <= 365 days while still delegating exclusively to RecurrenceFrequency.
                Instant cursor = anchor;
                int remaining = days;
                while (remaining > 0) {
                    int step = Math.min(remaining, 365);
                    cursor = RecurrenceFrequency.DAILY.nextOccurrence(cursor, step, zone.getId());
                    remaining -= step;
                }
                yield cursor;
            }
        };
        return nextInstant.atZone(zone).toLocalDate();
    }

    /**
     * Exact integer-minor-unit monthly equivalent (rounded HALF_UP via BigDecimal; never floating-point):
     * - MONTHLY: amount
     * - QUARTERLY: amount / 3
     * - HALF_YEARLY: amount / 6
     * - YEARLY: amount / 12
     * - WEEKLY: (amount * 52) / 12
     * - CUSTOM (N days): (amount * 365) / (N * 12)
     */
    public long monthlyEquivalentMinor(long amountMinor, Integer customIntervalDays) {
        if (amountMinor < 0) {
            throw new DomainValidationException("Invalid monetary amount", "Amount cannot be negative.");
        }
        BigDecimal amt = BigDecimal.valueOf(amountMinor);
        BigDecimal result = switch (this) {
            case MONTHLY -> amt;
            case QUARTERLY -> amt.divide(BigDecimal.valueOf(3), 0, RoundingMode.HALF_UP);
            case HALF_YEARLY -> amt.divide(BigDecimal.valueOf(6), 0, RoundingMode.HALF_UP);
            case YEARLY -> amt.divide(BigDecimal.valueOf(12), 0, RoundingMode.HALF_UP);
            case WEEKLY -> amt.multiply(BigDecimal.valueOf(52)).divide(BigDecimal.valueOf(12), 0, RoundingMode.HALF_UP);
            case CUSTOM -> {
                int days = validateCustomInterval(customIntervalDays);
                yield amt.multiply(BigDecimal.valueOf(365))
                        .divide(BigDecimal.valueOf((long) days * 12L), 0, RoundingMode.HALF_UP);
            }
        };
        return result.longValueExact();
    }

    /**
     * Exact integer-minor-unit annual equivalent (rounded HALF_UP via BigDecimal; never floating-point):
     * - MONTHLY: amount * 12
     * - QUARTERLY: amount * 4
     * - HALF_YEARLY: amount * 2
     * - YEARLY: amount
     * - WEEKLY: amount * 52
     * - CUSTOM (N days): (amount * 365) / N
     */
    public long annualEquivalentMinor(long amountMinor, Integer customIntervalDays) {
        if (amountMinor < 0) {
            throw new DomainValidationException("Invalid monetary amount", "Amount cannot be negative.");
        }
        BigDecimal amt = BigDecimal.valueOf(amountMinor);
        BigDecimal result = switch (this) {
            case MONTHLY -> amt.multiply(BigDecimal.valueOf(12));
            case QUARTERLY -> amt.multiply(BigDecimal.valueOf(4));
            case HALF_YEARLY -> amt.multiply(BigDecimal.valueOf(2));
            case YEARLY -> amt;
            case WEEKLY -> amt.multiply(BigDecimal.valueOf(52));
            case CUSTOM -> {
                int days = validateCustomInterval(customIntervalDays);
                yield amt.multiply(BigDecimal.valueOf(365)).divide(BigDecimal.valueOf(days), 0, RoundingMode.HALF_UP);
            }
        };
        return result.longValueExact();
    }
}
