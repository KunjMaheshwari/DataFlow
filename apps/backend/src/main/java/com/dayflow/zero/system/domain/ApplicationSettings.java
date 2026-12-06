package com.dayflow.zero.system.domain;

import com.dayflow.zero.common.ApiError;
import com.dayflow.zero.common.DomainValidationException;
import java.net.URI;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Strongly typed, validated, versionable persistent application settings grouped by category.
 * Persisted in SQLite app_settings under keys "settings.<category>".
 */
public record ApplicationSettings(
        int schemaVersion,
        AppearanceSettings appearance,
        RegionalSettings regional,
        GeneralSettings general,
        NotificationSettings notifications,
        ProductivitySettings productivity,
        AiSettings ai,
        BackupSettings backup
) {
    public static final int CURRENT_SCHEMA_VERSION = 1;
    public static final String STORAGE_PREFIX = "settings.";

    public enum Category {
        APPEARANCE("appearance"),
        REGIONAL("regional"),
        GENERAL("general"),
        NOTIFICATIONS("notifications"),
        PRODUCTIVITY("productivity"),
        AI("ai"),
        BACKUP("backup");

        private final String slug;

        Category(String slug) {
            this.slug = slug;
        }

        public String slug() {
            return slug;
        }

        public SettingKey storageKey() {
            return new SettingKey(STORAGE_PREFIX + slug);
        }

        public static Category fromSlug(String raw) {
            if (raw == null || raw.isBlank()) {
                throw new DomainValidationException(
                        "Invalid settings category",
                        "Settings category must be one of: appearance, regional, general, notifications, productivity, ai, backup.");
            }
            String normalized = raw.trim().toLowerCase(Locale.ROOT);
            for (Category c : values()) {
                if (c.slug.equals(normalized)) {
                    return c;
                }
            }
            throw new DomainValidationException(
                    "Unknown settings category",
                    "Category '" + raw + "' is not supported. Allowed: appearance, regional, general, notifications, productivity, ai, backup.");
        }
    }

    public static ApplicationSettings defaults() {
        return new ApplicationSettings(
                CURRENT_SCHEMA_VERSION,
                AppearanceSettings.defaults(),
                RegionalSettings.defaults(),
                GeneralSettings.defaults(),
                NotificationSettings.defaults(),
                ProductivitySettings.defaults(),
                AiSettings.defaults(),
                BackupSettings.defaults()
        );
    }

    public record AppearanceSettings(
            String theme,
            String accentColor,
            String density,
            boolean sidebarCollapsed
    ) {
        public static final Set<String> THEMES = Set.of("light", "dark", "system");
        public static final Set<String> ACCENTS = Set.of("cobalt", "emerald", "violet", "amber", "rose", "slate");
        public static final Set<String> DENSITIES = Set.of("comfortable", "compact");

        public AppearanceSettings {
            List<ApiError.FieldErrorDetail> errors = new ArrayList<>();
            if (theme == null || !THEMES.contains(theme)) {
                errors.add(new ApiError.FieldErrorDetail("theme", "Must be one of: " + THEMES));
            }
            if (accentColor == null || !ACCENTS.contains(accentColor)) {
                errors.add(new ApiError.FieldErrorDetail("accentColor", "Must be one of: " + ACCENTS));
            }
            if (density == null || !DENSITIES.contains(density)) {
                errors.add(new ApiError.FieldErrorDetail("density", "Must be one of: " + DENSITIES));
            }
            if (!errors.isEmpty()) {
                throw new DomainValidationException("Invalid appearance settings", "Appearance settings failed validation.", errors);
            }
        }

        public static AppearanceSettings defaults() {
            return new AppearanceSettings("system", "cobalt", "comfortable", false);
        }
    }

    public record RegionalSettings(
            String timezone,
            String dateFormat,
            String timeFormat,
            String firstDayOfWeek,
            String language
    ) {
        public static final Set<String> DATE_FORMATS = Set.of("YYYY-MM-DD", "MM/DD/YYYY", "DD/MM/YYYY", "MMM D, YYYY");
        public static final Set<String> TIME_FORMATS = Set.of("12h", "24h");
        public static final Set<String> FIRST_DAYS = Set.of("monday", "sunday", "saturday");
        public static final Set<String> LANGUAGES = Set.of("en", "es", "fr", "de", "ja", "hi");

        public RegionalSettings {
            List<ApiError.FieldErrorDetail> errors = new ArrayList<>();
            if (timezone == null || timezone.isBlank() || !isValidIanaZone(timezone)) {
                errors.add(new ApiError.FieldErrorDetail("timezone", "Must be a valid IANA timezone identifier."));
            }
            if (dateFormat == null || !DATE_FORMATS.contains(dateFormat)) {
                errors.add(new ApiError.FieldErrorDetail("dateFormat", "Must be one of: " + DATE_FORMATS));
            }
            if (timeFormat == null || !TIME_FORMATS.contains(timeFormat)) {
                errors.add(new ApiError.FieldErrorDetail("timeFormat", "Must be one of: " + TIME_FORMATS));
            }
            if (firstDayOfWeek == null || !FIRST_DAYS.contains(firstDayOfWeek)) {
                errors.add(new ApiError.FieldErrorDetail("firstDayOfWeek", "Must be one of: " + FIRST_DAYS));
            }
            if (language == null || !LANGUAGES.contains(language)) {
                errors.add(new ApiError.FieldErrorDetail("language", "Must be one of: " + LANGUAGES));
            }
            if (!errors.isEmpty()) {
                throw new DomainValidationException("Invalid regional settings", "Regional settings failed validation.", errors);
            }
        }

        public static RegionalSettings defaults() {
            return new RegionalSettings("UTC", "MMM D, YYYY", "12h", "monday", "en");
        }

        private static boolean isValidIanaZone(String zone) {
            try {
                ZoneId.of(zone);
                return ZoneId.getAvailableZoneIds().contains(zone) || "UTC".equals(zone);
            } catch (Exception e) {
                return false;
            }
        }
    }

    public record GeneralSettings(
            boolean confirmBeforeDelete,
            boolean showOnboarding,
            String defaultLandingPage
    ) {
        public static final Set<String> LANDING_PAGES = Set.of(
                "home", "inbox", "tasks", "commitments", "calendar", "planner");

        public GeneralSettings {
            if (defaultLandingPage == null || !LANDING_PAGES.contains(defaultLandingPage)) {
                throw new DomainValidationException(
                        "Invalid general settings",
                        "General settings failed validation.",
                        List.of(new ApiError.FieldErrorDetail(
                                "defaultLandingPage",
                                "Must be one of: " + LANDING_PAGES)));
            }
        }

        public static GeneralSettings defaults() {
            return new GeneralSettings(true, true, "home");
        }
    }

    public record NotificationSettings(
            boolean enabled,
            boolean soundEnabled,
            boolean reminderNotifications,
            boolean upcomingCommitmentNotifications,
            int defaultReminderLeadMinutes,
            String missedReminderPolicy,
            int missedReminderGraceMinutes,
            boolean genericNotificationText,
            boolean autoTaskReminders,
            boolean autoCommitmentReminders
    ) {
        public static final int MIN_LEAD_MINUTES = 0;
        public static final int MAX_LEAD_MINUTES = 1440;
        public static final int MIN_GRACE_MINUTES = 5;
        public static final int MAX_GRACE_MINUTES = 1440;
        public static final Set<String> MISSED_POLICIES = Set.of(
                "deliver_within_grace", "deliver_all", "mark_missed");

        public NotificationSettings {
            if (missedReminderPolicy == null || missedReminderPolicy.isBlank()) {
                missedReminderPolicy = "deliver_within_grace";
            }
            if (missedReminderGraceMinutes == 0) {
                missedReminderGraceMinutes = 60;
            }
            List<ApiError.FieldErrorDetail> errors = new ArrayList<>();
            if (defaultReminderLeadMinutes < MIN_LEAD_MINUTES || defaultReminderLeadMinutes > MAX_LEAD_MINUTES) {
                errors.add(new ApiError.FieldErrorDetail(
                        "defaultReminderLeadMinutes",
                        "Must be between " + MIN_LEAD_MINUTES + " and " + MAX_LEAD_MINUTES + " minutes."));
            }
            if (!MISSED_POLICIES.contains(missedReminderPolicy)) {
                errors.add(new ApiError.FieldErrorDetail(
                        "missedReminderPolicy",
                        "Must be one of: " + MISSED_POLICIES));
            }
            if (missedReminderGraceMinutes < MIN_GRACE_MINUTES || missedReminderGraceMinutes > MAX_GRACE_MINUTES) {
                errors.add(new ApiError.FieldErrorDetail(
                        "missedReminderGraceMinutes",
                        "Must be between " + MIN_GRACE_MINUTES + " and " + MAX_GRACE_MINUTES + " minutes."));
            }
            if (!errors.isEmpty()) {
                throw new DomainValidationException(
                        "Invalid notification settings",
                        "Notification settings failed validation.",
                        errors);
            }
        }

        public static NotificationSettings defaults() {
            return new NotificationSettings(
                    true, true, true, true, 15,
                    "deliver_within_grace", 60, false, false, false);
        }
    }

    public record ProductivitySettings(
            int defaultTaskDurationMinutes,
            String workingStartTime,
            String workingEndTime,
            List<String> workingDays,
            int dailyPlanningDurationMinutes,
            String defaultTaskPriority
    ) {
        public static final Set<String> VALID_DAYS = Set.of("mon", "tue", "wed", "thu", "fri", "sat", "sun");
        public static final Set<String> VALID_PRIORITIES = Set.of("low", "medium", "high", "urgent");

        public ProductivitySettings {
            List<ApiError.FieldErrorDetail> errors = new ArrayList<>();
            if (defaultTaskDurationMinutes < 5 || defaultTaskDurationMinutes > 480) {
                errors.add(new ApiError.FieldErrorDetail(
                        "defaultTaskDurationMinutes", "Must be between 5 and 480 minutes."));
            }
            if (dailyPlanningDurationMinutes < 5 || dailyPlanningDurationMinutes > 120) {
                errors.add(new ApiError.FieldErrorDetail(
                        "dailyPlanningDurationMinutes", "Must be between 5 and 120 minutes."));
            }
            LocalTime start = parseHhMm(workingStartTime);
            LocalTime end = parseHhMm(workingEndTime);
            if (start == null) {
                errors.add(new ApiError.FieldErrorDetail("workingStartTime", "Must be a valid HH:mm time."));
            }
            if (end == null) {
                errors.add(new ApiError.FieldErrorDetail("workingEndTime", "Must be a valid HH:mm time."));
            }
            if (start != null && end != null && !end.isAfter(start)) {
                errors.add(new ApiError.FieldErrorDetail(
                        "workingEndTime", "Working end time must be after working start time."));
            }
            if (workingDays == null || workingDays.isEmpty()) {
                errors.add(new ApiError.FieldErrorDetail("workingDays", "At least one working day must be selected."));
            } else {
                for (String day : workingDays) {
                    if (day == null || !VALID_DAYS.contains(day)) {
                        errors.add(new ApiError.FieldErrorDetail(
                                "workingDays", "Invalid working day '" + day + "'. Allowed: " + VALID_DAYS));
                        break;
                    }
                }
                workingDays = List.copyOf(new LinkedHashSet<>(workingDays));
            }
            if (defaultTaskPriority == null || !VALID_PRIORITIES.contains(defaultTaskPriority)) {
                errors.add(new ApiError.FieldErrorDetail(
                        "defaultTaskPriority", "Must be one of: " + VALID_PRIORITIES));
            }
            if (!errors.isEmpty()) {
                throw new DomainValidationException(
                        "Invalid productivity settings",
                        "Productivity settings failed validation.",
                        errors);
            }
        }

        public static ProductivitySettings defaults() {
            return new ProductivitySettings(
                    30,
                    "09:00",
                    "17:00",
                    List.of("mon", "tue", "wed", "thu", "fri"),
                    15,
                    "medium"
            );
        }

        private static LocalTime parseHhMm(String raw) {
            if (raw == null || !raw.matches("^\\d{2}:\\d{2}$")) {
                return null;
            }
            try {
                return LocalTime.parse(raw);
            } catch (DateTimeParseException e) {
                return null;
            }
        }
    }

    /**
     * Optional Local AI settings (Phase 12).
     * Disabled by default; strictly enforces loopback-only endpoints to prevent cloud exfiltration / SSRF.
     */
    public record AiSettings(
            boolean enabled,
            String provider,
            String ollamaEndpoint,
            String model,
            int timeoutSeconds
    ) {
        public static final Set<String> VALID_PROVIDERS = Set.of("none", "ollama");
        public static final Set<String> LOOPBACK_HOSTS = Set.of("127.0.0.1", "localhost", "::1", "[::1]");
        public static final int MIN_TIMEOUT_SECONDS = 2;
        public static final int MAX_TIMEOUT_SECONDS = 120;
        public static final String DEFAULT_OLLAMA_ENDPOINT = "http://127.0.0.1:11434";

        public AiSettings {
            if (provider == null || provider.isBlank()) {
                provider = "none";
            } else {
                provider = provider.trim().toLowerCase(Locale.ROOT);
            }
            if (ollamaEndpoint == null || ollamaEndpoint.isBlank()) {
                ollamaEndpoint = DEFAULT_OLLAMA_ENDPOINT;
            } else {
                ollamaEndpoint = ollamaEndpoint.trim().replaceAll("/+$", "");
            }
            model = model == null ? "" : model.trim();
            if (timeoutSeconds == 0) {
                timeoutSeconds = 30;
            }

            List<ApiError.FieldErrorDetail> errors = new ArrayList<>();
            if (!VALID_PROVIDERS.contains(provider)) {
                errors.add(new ApiError.FieldErrorDetail("provider", "Must be one of: " + VALID_PROVIDERS));
            }
            if (!isValidLoopbackEndpoint(ollamaEndpoint)) {
                errors.add(new ApiError.FieldErrorDetail(
                        "ollamaEndpoint",
                        "AI endpoint must be a valid local loopback HTTP(S) URL (127.0.0.1, localhost, or ::1). Cloud URLs are not permitted."));
            }
            if (model.length() > 120 || model.matches(".*[\\p{Cntrl}].*")) {
                errors.add(new ApiError.FieldErrorDetail("model", "Model name must be <= 120 printable characters."));
            }
            if (timeoutSeconds < MIN_TIMEOUT_SECONDS || timeoutSeconds > MAX_TIMEOUT_SECONDS) {
                errors.add(new ApiError.FieldErrorDetail(
                        "timeoutSeconds",
                        "Must be between " + MIN_TIMEOUT_SECONDS + " and " + MAX_TIMEOUT_SECONDS + " seconds."));
            }
            if (!errors.isEmpty()) {
                throw new DomainValidationException("Invalid AI settings", "AI settings failed validation.", errors);
            }
        }

        public static AiSettings defaults() {
            return new AiSettings(false, "none", DEFAULT_OLLAMA_ENDPOINT, "", 30);
        }

        public static boolean isValidLoopbackEndpoint(String raw) {
            if (raw == null || raw.isBlank() || raw.length() > 200) {
                return false;
            }
            try {
                URI uri = URI.create(raw);
                String scheme = uri.getScheme();
                String host = uri.getHost();
                if (scheme == null || host == null) {
                    return false;
                }
                String lowerScheme = scheme.toLowerCase(Locale.ROOT);
                if (!"http".equals(lowerScheme) && !"https".equals(lowerScheme)) {
                    return false;
                }
                if (uri.getUserInfo() != null) {
                    return false;
                }
                return LOOPBACK_HOSTS.contains(host.toLowerCase(Locale.ROOT));
            } catch (Exception e) {
                return false;
            }
        }
    }

    /**
     * Local Backup & Retention Settings (Phase 13).
     * 100% local filesystem storage; zero cloud dependencies.
     */
    public record BackupSettings(
            boolean autoBackupEnabled,
            String schedule,
            int maxBackups,
            int retentionDays,
            String destinationDir
    ) {
        public static final Set<String> VALID_SCHEDULES = Set.of("manual", "daily", "weekly");

        public BackupSettings {
            schedule = (schedule == null || schedule.isBlank()) ? "weekly" : schedule.trim().toLowerCase(Locale.ROOT);
            if (maxBackups == 0) maxBackups = 10;
            if (retentionDays == 0) retentionDays = 30;
            destinationDir = destinationDir == null ? "" : destinationDir.trim();

            List<ApiError.FieldErrorDetail> errors = new ArrayList<>();
            if (!VALID_SCHEDULES.contains(schedule)) {
                errors.add(new ApiError.FieldErrorDetail("schedule", "Must be one of: " + VALID_SCHEDULES));
            }
            if (maxBackups < 1 || maxBackups > 50) {
                errors.add(new ApiError.FieldErrorDetail("maxBackups", "Must be between 1 and 50."));
            }
            if (retentionDays < 1 || retentionDays > 365) {
                errors.add(new ApiError.FieldErrorDetail("retentionDays", "Must be between 1 and 365 days."));
            }
            if (destinationDir.length() > 300 || destinationDir.contains("..") || destinationDir.matches(".*[\\p{Cntrl}].*")) {
                errors.add(new ApiError.FieldErrorDetail("destinationDir", "Invalid local backup destination path."));
            }
            if (!errors.isEmpty()) {
                throw new DomainValidationException("Invalid backup settings", "Backup settings failed validation.", errors);
            }
        }

        public static BackupSettings defaults() {
            return new BackupSettings(false, "weekly", 10, 30, "");
        }
    }
}
