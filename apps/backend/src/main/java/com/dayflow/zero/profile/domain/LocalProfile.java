package com.dayflow.zero.profile.domain;

import com.dayflow.zero.common.ApiError;
import com.dayflow.zero.common.DomainValidationException;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Single local personal profile domain model with framework-independent invariant checks.
 */
public record LocalProfile(
        String id,
        String displayName,
        String email,
        String avatarFilename,
        String avatarMimeType,
        String preferredLanguage,
        String timezone,
        Instant createdAt,
        Instant updatedAt
) {
    public static final int MAX_DISPLAY_NAME_LENGTH = 80;
    public static final int MAX_EMAIL_LENGTH = 254;
    public static final Set<String> SUPPORTED_LANGUAGES = Set.of("en", "es", "fr", "de", "ja", "hi");

    private static final Pattern EMAIL_PATTERN =
            Pattern.compile("^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$");

    public LocalProfile {
        List<ApiError.FieldErrorDetail> errors = new ArrayList<>();

        if (displayName == null || displayName.trim().isEmpty()) {
            errors.add(new ApiError.FieldErrorDetail("displayName", "Display name must not be blank."));
        } else if (displayName.trim().length() > MAX_DISPLAY_NAME_LENGTH) {
            errors.add(new ApiError.FieldErrorDetail(
                    "displayName",
                    "Display name must be at most " + MAX_DISPLAY_NAME_LENGTH + " characters."));
        }

        if (email != null && !email.isBlank()) {
            String trimmedEmail = email.trim();
            if (trimmedEmail.length() > MAX_EMAIL_LENGTH || !EMAIL_PATTERN.matcher(trimmedEmail).matches()) {
                errors.add(new ApiError.FieldErrorDetail("email", "Email address must be valid when provided."));
            }
            email = trimmedEmail;
        } else {
            email = null;
        }

        if (preferredLanguage == null || !SUPPORTED_LANGUAGES.contains(preferredLanguage)) {
            errors.add(new ApiError.FieldErrorDetail(
                    "preferredLanguage",
                    "Unsupported language. Allowed values: " + SUPPORTED_LANGUAGES));
        }

        if (timezone == null || timezone.isBlank() || !isValidIanaTimezone(timezone)) {
            errors.add(new ApiError.FieldErrorDetail(
                    "timezone",
                    "Timezone must be a valid IANA timezone identifier (e.g., UTC, America/New_York)."));
        }

        if (!errors.isEmpty()) {
            throw new DomainValidationException(
                    "Invalid profile fields",
                    "One or more profile fields failed validation.",
                    errors);
        }

        displayName = displayName.trim();
    }

    public boolean hasAvatar() {
        return avatarFilename != null && !avatarFilename.isBlank();
    }

    public static boolean isValidIanaTimezone(String zone) {
        try {
            ZoneId.of(zone);
            return ZoneId.getAvailableZoneIds().contains(zone) || "UTC".equals(zone);
        } catch (Exception e) {
            return false;
        }
    }
}
