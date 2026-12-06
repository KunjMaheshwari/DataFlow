package com.dayflow.zero.personaladmin.domain;

import com.dayflow.zero.common.DomainValidationException;
import java.math.BigDecimal;
import java.util.Currency;
import java.util.Locale;

/**
 * ISO 4217 currency validation and minor-unit conversion rules.
 * Never uses floating-point arithmetic and never converts between currencies.
 */
public final class CurrencyRules {

    private CurrencyRules() {}

    public static String validateRequiredCurrency(String raw, String fallbackDefault) {
        String candidate = (raw == null || raw.isBlank()) ? fallbackDefault : raw;
        if (candidate == null || candidate.isBlank()) {
            throw new DomainValidationException("Missing currency", "An ISO 4217 3-letter currency code is required.");
        }
        String normalized = candidate.trim().toUpperCase(Locale.ROOT);
        if (normalized.length() != 3) {
            throw new DomainValidationException(
                    "Invalid currency code",
                    "Currency '" + raw + "' must be a valid 3-letter ISO 4217 code.");
        }
        try {
            Currency.getInstance(normalized);
            return normalized;
        } catch (IllegalArgumentException e) {
            throw new DomainValidationException(
                    "Unsupported currency code",
                    "Currency '" + raw + "' is not a valid ISO 4217 currency code.");
        }
    }

    public static int minorUnitDigits(String currencyCode) {
        if (currencyCode == null || currencyCode.isBlank()) {
            return 2;
        }
        try {
            int digits = Currency.getInstance(currencyCode).getDefaultFractionDigits();
            return Math.max(digits, 0);
        } catch (IllegalArgumentException e) {
            return 2;
        }
    }

    public static BigDecimal toMajorUnits(long amountMinor, String currencyCode) {
        return BigDecimal.valueOf(amountMinor, minorUnitDigits(currencyCode));
    }

    public static String inferDefaultCurrency(String timezone, String language) {
        if (timezone != null) {
            String tz = timezone.trim();
            if (tz.equals("Asia/Kolkata") || tz.equals("Asia/Calcutta")) return "INR";
            if (tz.equals("Europe/London")) return "GBP";
            if (tz.equals("Asia/Tokyo")) return "JPY";
            if (tz.startsWith("Europe/")) return "EUR";
        }
        if (language != null) {
            String lang = language.trim().toLowerCase(Locale.ROOT);
            if (lang.equals("hi")) return "INR";
            if (lang.equals("ja")) return "JPY";
            if (lang.equals("de") || lang.equals("fr") || lang.equals("es")) return "EUR";
        }
        return "USD";
    }
}
