package com.dayflow.zero.personaladmin.domain;

import com.dayflow.zero.common.DomainValidationException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;

/**
 * Pure, framework-independent domain models for Personal Admin & Financial Obligations.
 */
public final class PersonalAdminModels {

    private PersonalAdminModels() {}

    public static final int BILL_DUE_SOON_DAYS = 7;
    public static final int SUBSCRIPTION_RENEWAL_SOON_DAYS = 14;
    public static final int EXPIRY_SOON_DAYS = 30;

    public enum BillStoredStatus {
        UPCOMING, PAID, CANCELLED;

        public static BillStoredStatus parse(String raw) {
            if (raw == null || raw.isBlank()) return UPCOMING;
            try {
                return valueOf(raw.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException e) {
                throw new DomainValidationException(
                        "Invalid bill status",
                        "Stored bill status must be UPCOMING, PAID, or CANCELLED.");
            }
        }
    }

    public enum BillEffectiveStatus {
        UPCOMING, DUE, PAID, OVERDUE, CANCELLED
    }

    public enum SubscriptionStatus {
        ACTIVE, CANCELLED;

        public static SubscriptionStatus parse(String raw) {
            if (raw == null || raw.isBlank()) return ACTIVE;
            try {
                return valueOf(raw.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException e) {
                throw new DomainValidationException(
                        "Invalid subscription status",
                        "Subscription status must be ACTIVE or CANCELLED.");
            }
        }
    }

    public enum InsuranceCoverageType {
        HEALTH, VEHICLE, LIFE, TRAVEL, HOME, OTHER;

        public static InsuranceCoverageType parse(String raw) {
            if (raw == null || raw.isBlank()) return HEALTH;
            try {
                return valueOf(raw.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException e) {
                throw new DomainValidationException(
                        "Invalid insurance coverage type",
                        "Coverage type must be HEALTH, VEHICLE, LIFE, TRAVEL, HOME, or OTHER.");
            }
        }
    }

    public enum PolicyStatus {
        ACTIVE, CANCELLED;

        public static PolicyStatus parse(String raw) {
            if (raw == null || raw.isBlank()) return ACTIVE;
            try {
                return valueOf(raw.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException e) {
                throw new DomainValidationException(
                        "Invalid policy status",
                        "Policy status must be ACTIVE or CANCELLED.");
            }
        }
    }

    public enum ExpiryEffectiveStatus {
        ACTIVE, EXPIRING_SOON, EXPIRED, CANCELLED
    }

    public enum DocumentCategory {
        DRIVING_LICENCE, PASSPORT, VEHICLE_REGISTRATION, IDENTITY, CERTIFICATE, MEMBERSHIP, OTHER;

        public static DocumentCategory parse(String raw) {
            if (raw == null || raw.isBlank()) return OTHER;
            try {
                return valueOf(raw.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException e) {
                throw new DomainValidationException(
                        "Invalid document category",
                        "Document category must be DRIVING_LICENCE, PASSPORT, VEHICLE_REGISTRATION, IDENTITY, CERTIFICATE, MEMBERSHIP, or OTHER.");
            }
        }
    }

    public static BillEffectiveStatus deriveBillStatus(BillStoredStatus stored, LocalDate dueDate, LocalDate today) {
        if (stored == BillStoredStatus.PAID) return BillEffectiveStatus.PAID;
        if (stored == BillStoredStatus.CANCELLED) return BillEffectiveStatus.CANCELLED;
        if (dueDate.isBefore(today)) return BillEffectiveStatus.OVERDUE;
        if (!dueDate.isAfter(today.plusDays(BILL_DUE_SOON_DAYS))) return BillEffectiveStatus.DUE;
        return BillEffectiveStatus.UPCOMING;
    }

    public static ExpiryEffectiveStatus deriveExpiryStatus(LocalDate expirationDate, LocalDate today, boolean cancelled) {
        if (cancelled) return ExpiryEffectiveStatus.CANCELLED;
        if (expirationDate.isBefore(today)) return ExpiryEffectiveStatus.EXPIRED;
        if (!expirationDate.isAfter(today.plusDays(EXPIRY_SOON_DAYS))) {
            return ExpiryEffectiveStatus.EXPIRING_SOON;
        }
        return ExpiryEffectiveStatus.ACTIVE;
    }

    public static String requireNonBlank(String value, String fieldName, int maxLen) {
        if (value == null || value.isBlank()) {
            throw new DomainValidationException("Missing required field", "Field '" + fieldName + "' is required.");
        }
        String trimmed = value.trim();
        if (trimmed.length() > maxLen) {
            throw new DomainValidationException(
                    "Field too long",
                    "Field '" + fieldName + "' must not exceed " + maxLen + " characters.");
        }
        return trimmed;
    }

    public static String sanitizeOptional(String value, int maxLen) {
        if (value == null) return "";
        String trimmed = value.trim();
        if (trimmed.length() > maxLen) {
            throw new DomainValidationException("Field too long", "Value must not exceed " + maxLen + " characters.");
        }
        return trimmed;
    }

    public static long validateNonNegativeAmount(Long amountMinor, String fieldName) {
        if (amountMinor == null || amountMinor < 0) {
            throw new DomainValidationException(
                    "Invalid monetary amount",
                    "Field '" + fieldName + "' must be a non-negative integer minor-unit amount.");
        }
        return amountMinor;
    }

    public static void validateDateOrder(LocalDate start, LocalDate end, String startField, String endField) {
        if (start != null && end != null && end.isBefore(start)) {
            throw new DomainValidationException(
                    "Invalid date range",
                    "'" + endField + "' must be on or after '" + startField + "'.");
        }
    }

    public static String validateWebsiteUrl(String url) {
        String cleaned = sanitizeOptional(url, 500);
        if (cleaned.isEmpty()) return "";
        String lower = cleaned.toLowerCase(Locale.ROOT);
        if (!lower.startsWith("https://") && !lower.startsWith("http://")) {
            throw new DomainValidationException(
                    "Invalid website URL",
                    "Website URL must start with http:// or https://.");
        }
        return cleaned;
    }

    public static String maskSensitiveIdentifier(String raw) {
        if (raw == null || raw.isBlank()) return "";
        String trimmed = raw.trim();
        if (trimmed.length() <= 4) return "****";
        return "****" + trimmed.substring(trimmed.length() - 4);
    }

    public record AdminBill(
            String id,
            String title,
            String provider,
            String category,
            long amountMinor,
            String currency,
            BillingFrequency billingFrequency,
            Integer customIntervalDays,
            LocalDate billingDate,
            LocalDate dueDate,
            BillStoredStatus status,
            BillEffectiveStatus effectiveStatus,
            long daysUntilDue,
            String paymentMethod,
            String notes,
            String attachmentId,
            String documentReference,
            String linkedCommitmentId,
            String linkedReminderId,
            Instant archivedAt,
            Instant createdAt,
            Instant updatedAt
    ) {}

    public record BillPaymentRecord(
            String id,
            String billId,
            LocalDate paymentDate,
            long amountPaidMinor,
            String currency,
            String referenceId,
            String paymentMethod,
            String notes,
            Instant createdAt
    ) {}

    public record RecordPaymentResult(
            BillPaymentRecord payment,
            AdminBill bill
    ) {}

    public record AdminSubscription(
            String id,
            String name,
            String provider,
            String category,
            long costMinor,
            String currency,
            BillingFrequency billingFrequency,
            Integer customIntervalDays,
            long monthlyEquivalentMinor,
            long annualEquivalentMinor,
            LocalDate startDate,
            LocalDate nextRenewalDate,
            LocalDate cancellationDate,
            boolean autoRenew,
            SubscriptionStatus status,
            boolean renewalApproaching,
            Long daysUntilRenewal,
            String websiteUrl,
            String notes,
            String linkedCommitmentId,
            String linkedReminderId,
            Instant archivedAt,
            Instant createdAt,
            Instant updatedAt
    ) {}

    public record CurrencyCostSummary(
            String currency,
            int minorUnitDigits,
            long activeCount,
            long monthlyEquivalentMinor,
            long annualEquivalentMinor
    ) {}

    public record SubscriptionListResponse(
            List<AdminSubscription> items,
            int page,
            int size,
            long totalElements,
            int totalPages,
            List<CurrencyCostSummary> costSummaries
    ) {}

    public record AdminInsurancePolicy(
            String id,
            String policyName,
            String provider,
            String policyNumber,
            String maskedPolicyNumber,
            InsuranceCoverageType coverageType,
            long premiumMinor,
            String currency,
            LocalDate startDate,
            LocalDate expirationDate,
            BillingFrequency renewalFrequency,
            Integer customIntervalDays,
            PolicyStatus status,
            ExpiryEffectiveStatus effectiveStatus,
            long daysUntilExpiration,
            String notes,
            String attachmentId,
            String documentReference,
            String linkedCommitmentId,
            String linkedReminderId,
            Instant archivedAt,
            Instant createdAt,
            Instant updatedAt
    ) {}

    public record AdminWarranty(
            String id,
            String productName,
            String brand,
            String model,
            String serialNumber,
            LocalDate purchaseDate,
            Long purchasePriceMinor,
            String currency,
            LocalDate warrantyStartDate,
            LocalDate warrantyExpirationDate,
            long warrantyDurationDays,
            ExpiryEffectiveStatus effectiveStatus,
            long daysUntilExpiration,
            String seller,
            String attachmentId,
            String receiptReference,
            String notes,
            String linkedReminderId,
            Instant archivedAt,
            Instant createdAt,
            Instant updatedAt
    ) {
        public static long computeDurationDays(LocalDate start, LocalDate end) {
            return Math.max(0L, ChronoUnit.DAYS.between(start, end));
        }
    }

    public record AdminExpiringDocument(
            String id,
            String documentName,
            DocumentCategory documentCategory,
            String issuingAuthority,
            String documentNumber,
            String maskedDocumentNumber,
            LocalDate issueDate,
            LocalDate expirationDate,
            ExpiryEffectiveStatus effectiveStatus,
            long daysUntilExpiration,
            String attachmentId,
            String documentReference,
            String notes,
            String linkedReminderId,
            Instant archivedAt,
            Instant createdAt,
            Instant updatedAt
    ) {}

    public record ObligationTimelineItem(
            String id,
            String section,
            String title,
            String subtitle,
            LocalDate targetDate,
            long daysRemaining,
            String statusLabel,
            boolean overdue,
            Long amountMinor,
            String currency
    ) {}

    public record PersonalAdminOverview(
            String defaultCurrency,
            String timezone,
            long totalActiveObligations,
            long billsDueSoon,
            long overdueBills,
            long upcomingSubscriptionRenewals,
            long insuranceRenewalsSoon,
            long expiringWarranties,
            long expiringDocuments,
            long overdueObligations,
            List<CurrencyCostSummary> subscriptionCostSummaries,
            List<ObligationTimelineItem> upcomingTimeline
    ) {}
}
