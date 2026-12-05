package com.dayflow.zero.personaladmin.domain;

import com.dayflow.zero.common.DomainValidationException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Pure domain models, enums, precise BigDecimal monetary utilities, and recurrence math
 * for Personal Admin & Financial Obligations.
 */
public final class PersonalAdminModels {

    private PersonalAdminModels() {}

    public enum ObligationCategory {
        UTILITIES, HOUSING, TELECOM, CREDIT_CARD, LOAN_EMI,
        INSURANCE, MAINTENANCE, EDUCATION, TAX, HEALTHCARE, OTHER;

        public static ObligationCategory parse(String raw) {
            if (raw == null || raw.isBlank()) return OTHER;
            try {
                return valueOf(raw.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException e) {
                throw new DomainValidationException(
                        "Invalid obligation category",
                        "Category '" + raw + "' is not supported.");
            }
        }
    }

    public enum BillingFrequency {
        ONE_TIME, WEEKLY, MONTHLY, QUARTERLY, HALF_YEARLY, YEARLY;

        public static BillingFrequency parse(String raw) {
            if (raw == null || raw.isBlank()) return ONE_TIME;
            try {
                return valueOf(raw.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException e) {
                throw new DomainValidationException(
                        "Invalid billing frequency",
                        "Billing frequency '" + raw + "' is not supported.");
            }
        }

        public LocalDate nextDate(LocalDate from) {
            return switch (this) {
                case ONE_TIME -> null;
                case WEEKLY -> from.plusWeeks(1);
                case MONTHLY -> from.plusMonths(1);
                case QUARTERLY -> from.plusMonths(3);
                case HALF_YEARLY -> from.plusMonths(6);
                case YEARLY -> from.plusYears(1);
            };
        }

        public BigDecimal monthlyMultiplier() {
            return switch (this) {
                case ONE_TIME -> BigDecimal.ZERO;
                case WEEKLY -> new BigDecimal("52").divide(new BigDecimal("12"), 6, RoundingMode.HALF_UP);
                case MONTHLY -> BigDecimal.ONE;
                case QUARTERLY -> BigDecimal.ONE.divide(new BigDecimal("3"), 6, RoundingMode.HALF_UP);
                case HALF_YEARLY -> BigDecimal.ONE.divide(new BigDecimal("6"), 6, RoundingMode.HALF_UP);
                case YEARLY -> BigDecimal.ONE.divide(new BigDecimal("12"), 6, RoundingMode.HALF_UP);
            };
        }

        public BigDecimal annualMultiplier() {
            return switch (this) {
                case ONE_TIME -> BigDecimal.ZERO;
                case WEEKLY -> new BigDecimal("52");
                case MONTHLY -> new BigDecimal("12");
                case QUARTERLY -> new BigDecimal("4");
                case HALF_YEARLY -> new BigDecimal("2");
                case YEARLY -> BigDecimal.ONE;
            };
        }
    }

    public enum ObligationStatus {
        UNPAID, PARTIALLY_PAID, PAID, CANCELLED;

        public enum EffectiveStatus {
            UNPAID, PARTIALLY_PAID, PAID, OVERDUE, CANCELLED
        }

        public EffectiveStatus deriveEffective(LocalDate dueDate, LocalDate today) {
            if ((this == UNPAID || this == PARTIALLY_PAID) && dueDate != null && dueDate.isBefore(today)) {
                return EffectiveStatus.OVERDUE;
            }
            return EffectiveStatus.valueOf(this.name());
        }

        public static ObligationStatus parse(String raw) {
            if (raw == null || raw.isBlank()) return UNPAID;
            try {
                return valueOf(raw.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException e) {
                throw new DomainValidationException(
                        "Invalid obligation status",
                        "Status '" + raw + "' is not supported.");
            }
        }
    }

    public enum PaymentRecordStatus {
        RECORDED, REVERSED, CORRECTION
    }

    public enum SubscriptionCategory {
        STREAMING, MUSIC, CLOUD_STORAGE, SOFTWARE,
        MEMBERSHIP, DOMAIN_HOSTING, NEWS_MEDIA, OTHER;

        public static SubscriptionCategory parse(String raw) {
            if (raw == null || raw.isBlank()) return SOFTWARE;
            try {
                return valueOf(raw.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException e) {
                throw new DomainValidationException(
                        "Invalid subscription category",
                        "Subscription category '" + raw + "' is not supported.");
            }
        }
    }

    public enum SubscriptionStatus {
        ACTIVE, CANCELLED, ARCHIVED
    }

    public record FinancialObligation(
            String id,
            String recurrenceGroupId,
            String name,
            ObligationCategory category,
            String description,
            BigDecimal amount,
            boolean variableAmount,
            String currency,
            LocalDate dueDate,
            BillingFrequency billingFrequency,
            ObligationStatus status,
            ObligationStatus.EffectiveStatus effectiveStatus,
            BigDecimal totalPaid,
            BigDecimal remainingBalance,
            String paymentMethod,
            String provider,
            String notes,
            LocalDate startDate,
            LocalDate endDate,
            List<Integer> reminderDaysBefore,
            boolean remindIfOverdue,
            Instant archivedAt,
            Instant createdAt,
            Instant updatedAt
    ) {}

    public record PaymentRecord(
            String id,
            String obligationId,
            BigDecimal amountPaid,
            String currency,
            LocalDate paymentDate,
            String paymentMethod,
            String transactionReference,
            String notes,
            PaymentRecordStatus recordStatus,
            String correctsPaymentId,
            String idempotencyKey,
            Instant createdAt
    ) {}

    public record ObligationDetails(
            FinancialObligation obligation,
            List<PaymentRecord> payments
    ) {}

    public record RecordPaymentResult(
            PaymentRecord payment,
            FinancialObligation updatedObligation,
            FinancialObligation nextRecurrenceObligation
    ) {}

    public record Subscription(
            String id,
            String name,
            String provider,
            SubscriptionCategory category,
            BigDecimal amount,
            String currency,
            BillingFrequency billingCycle,
            LocalDate startDate,
            LocalDate nextBillingDate,
            LocalDate renewalDate,
            boolean autoRenewal,
            String paymentMethod,
            SubscriptionStatus status,
            Instant cancelledAt,
            Instant archivedAt,
            String notes,
            Instant lastReviewedAt,
            boolean potentiallyForgotten,
            BigDecimal estimatedMonthlyAmount,
            BigDecimal estimatedAnnualAmount,
            Instant createdAt,
            Instant updatedAt
    ) {}

    public record CurrencyTotals(
            String currency,
            BigDecimal totalOutstanding,
            BigDecimal dueToday,
            BigDecimal dueThisWeek,
            BigDecimal overdueAmount,
            BigDecimal paidThisMonth,
            BigDecimal estimatedMonthlySubscriptions,
            BigDecimal estimatedAnnualSubscriptions
    ) {}

    public record CategoryExpenditure(
            String category,
            String currency,
            BigDecimal totalDue,
            BigDecimal totalPaid
    ) {}

    public record FinancialDeadlineItem(
            String id,
            String itemType,
            String title,
            String category,
            LocalDate date,
            BigDecimal amount,
            String currency,
            String status
    ) {}

    public record FinancialOverview(
            LocalDate asOfDate,
            long activeObligationsCount,
            long dueTodayCount,
            long dueThisWeekCount,
            long overdueCount,
            long partiallyPaidCount,
            long paidThisMonthCount,
            double paymentCompletionRatePercent,
            long activeSubscriptionsCount,
            long upcomingRenewalsCount,
            long cancelledSubscriptionsCount,
            long potentiallyForgottenSubscriptionsCount,
            Map<String, CurrencyTotals> totalsByCurrency,
            List<CategoryExpenditure> categoryBreakdown,
            List<FinancialDeadlineItem> upcomingDeadlines
    ) {}

    public record SubscriptionSummary(
            long activeCount,
            long cancelledCount,
            long upcomingRenewalsNext30Days,
            long potentiallyForgottenCount,
            Map<String, BigDecimal> estimatedMonthlyByCurrency,
            Map<String, BigDecimal> estimatedAnnualByCurrency
    ) {}

    /* Shared validation & precise decimal helpers */
    public static String validateName(String raw, String label) {
        if (raw == null || raw.trim().isEmpty()) {
            throw new DomainValidationException("Invalid " + label, label + " must not be blank.");
        }
        String t = raw.trim();
        if (t.length() > 200) {
            throw new DomainValidationException(label + " too long", label + " must be at most 200 characters.");
        }
        return t;
    }

    public static BigDecimal validateAmount(BigDecimal raw, boolean allowZero) {
        if (raw == null) {
            throw new DomainValidationException("Missing amount", "Monetary amount is required.");
        }
        BigDecimal scaled = raw.setScale(2, RoundingMode.HALF_UP);
        int cmp = scaled.compareTo(BigDecimal.ZERO);
        if (cmp < 0 || (!allowZero && cmp == 0)) {
            throw new DomainValidationException(
                    "Invalid monetary amount",
                    allowZero ? "Amount cannot be negative." : "Amount must be greater than zero.");
        }
        return scaled;
    }

    public static String validateCurrency(String raw) {
        if (raw == null || raw.trim().length() != 3 || !raw.trim().matches("^[A-Za-z]{3}$")) {
            throw new DomainValidationException(
                    "Invalid currency",
                    "Currency must be a 3-letter ISO-4217 code (e.g., USD, INR, EUR).");
        }
        return raw.trim().toUpperCase(Locale.ROOT);
    }

    public static List<Integer> validateReminderDays(List<Integer> raw) {
        if (raw == null) return List.of(3, 1, 0);
        List<Integer> cleaned = new ArrayList<>();
        for (Integer d : raw) {
            if (d == null || d < 0 || d > 90) {
                throw new DomainValidationException(
                        "Invalid reminder lead days",
                        "Reminder days before due date must be between 0 and 90.");
            }
            if (!cleaned.contains(d)) cleaned.add(d);
        }
        return List.copyOf(cleaned);
    }

    public static String serializeReminderDays(List<Integer> days) {
        if (days == null || days.isEmpty()) return "";
        return String.join(",", days.stream().map(String::valueOf).toList());
    }

    public static List<Integer> parseReminderDays(String csv) {
        if (csv == null || csv.isBlank()) return List.of();
        List<Integer> out = new ArrayList<>();
        for (String part : csv.split(",")) {
            String trimmed = part.trim();
            if (!trimmed.isEmpty()) {
                out.add(Integer.parseInt(trimmed));
            }
        }
        return List.copyOf(out);
    }

    public static BigDecimal parseDecimal(String raw) {
        if (raw == null || raw.isBlank()) return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        return new BigDecimal(raw.trim()).setScale(2, RoundingMode.HALF_UP);
    }
}
