package com.dayflow.zero.system.application;

import com.dayflow.zero.common.DomainValidationException;
import com.dayflow.zero.system.domain.ApplicationSettings;
import com.dayflow.zero.system.domain.ApplicationSettings.AiSettings;
import com.dayflow.zero.system.domain.ApplicationSettings.AppearanceSettings;
import com.dayflow.zero.system.domain.ApplicationSettings.BackupSettings;
import com.dayflow.zero.system.domain.ApplicationSettings.Category;
import com.dayflow.zero.system.domain.ApplicationSettings.GeneralSettings;
import com.dayflow.zero.system.domain.ApplicationSettings.NotificationSettings;
import com.dayflow.zero.system.domain.ApplicationSettings.ProductivitySettings;
import com.dayflow.zero.system.domain.ApplicationSettings.RegionalSettings;
import com.dayflow.zero.system.infrastructure.SystemSettingsRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Manages structured, validated, persistent application settings backed by SQLite app_settings.
 */
@Service
public class SettingsService {

    private static final Logger log = LoggerFactory.getLogger(SettingsService.class);

    public record ResetResult(String resetScope, ApplicationSettings settings) {}

    private final SystemSettingsRepository repository;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public SettingsService(
            SystemSettingsRepository repository,
            ObjectMapper objectMapper,
            Clock clock) {
        this.repository = repository;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public ApplicationSettings getAllSettings() {
        Map<String, String> raw = repository.findAllRaw();
        return new ApplicationSettings(
                ApplicationSettings.CURRENT_SCHEMA_VERSION,
                readOrDefault(raw, Category.APPEARANCE, AppearanceSettings.class, AppearanceSettings.defaults()),
                readOrDefault(raw, Category.REGIONAL, RegionalSettings.class, RegionalSettings.defaults()),
                readOrDefault(raw, Category.GENERAL, GeneralSettings.class, GeneralSettings.defaults()),
                readOrDefault(raw, Category.NOTIFICATIONS, NotificationSettings.class, NotificationSettings.defaults()),
                readOrDefault(raw, Category.PRODUCTIVITY, ProductivitySettings.class, ProductivitySettings.defaults()),
                readOrDefault(raw, Category.AI, AiSettings.class, AiSettings.defaults()),
                readOrDefault(raw, Category.BACKUP, BackupSettings.class, BackupSettings.defaults())
        );
    }

    @Transactional(readOnly = true)
    public Object getCategory(Category category) {
        ApplicationSettings all = getAllSettings();
        return switch (category) {
            case APPEARANCE -> all.appearance();
            case REGIONAL -> all.regional();
            case GENERAL -> all.general();
            case NOTIFICATIONS -> all.notifications();
            case PRODUCTIVITY -> all.productivity();
            case AI -> all.ai();
            case BACKUP -> all.backup();
        };
    }

    @Transactional
    public Object patchCategory(Category category, JsonNode patch) {
        if (patch == null || !patch.isObject() || patch.isEmpty()) {
            throw new DomainValidationException(
                    "Empty settings patch",
                    "Patch payload must be a non-empty JSON object.");
        }

        ApplicationSettings current = getAllSettings();
        Object updated = switch (category) {
            case APPEARANCE -> mergeAppearance(current.appearance(), patch);
            case REGIONAL -> mergeRegional(current.regional(), patch);
            case GENERAL -> mergeGeneral(current.general(), patch);
            case NOTIFICATIONS -> mergeNotifications(current.notifications(), patch);
            case PRODUCTIVITY -> mergeProductivity(current.productivity(), patch);
            case AI -> mergeAi(current.ai(), patch);
            case BACKUP -> mergeBackup(current.backup(), patch);
        };

        try {
            String json = objectMapper.writeValueAsString(updated);
            repository.upsert(category.storageKey(), json, clock.instant());
            log.info("Updated settings category={}", category.slug());
            return updated;
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to serialize settings category " + category.slug(), e);
        }
    }

    /**
     * Resets either a single settings category or all application settings to defaults.
     * Never modifies or deletes local_profile.
     */
    @Transactional
    public ResetResult reset(Category categoryOrNull) {
        if (categoryOrNull == null) {
            repository.deleteByPrefix(ApplicationSettings.STORAGE_PREFIX);
            log.info("Reset all application settings to defaults");
            return new ResetResult("all", getAllSettings());
        }
        repository.deleteByKey(categoryOrNull.storageKey());
        log.info("Reset settings category={} to defaults", categoryOrNull.slug());
        return new ResetResult(categoryOrNull.slug(), getAllSettings());
    }

    private AppearanceSettings mergeAppearance(AppearanceSettings cur, JsonNode p) {
        rejectUnknownFields(p, Set.of("theme", "accentColor", "density", "sidebarCollapsed"));
        return new AppearanceSettings(
                strOr(p, "theme", cur.theme()),
                strOr(p, "accentColor", cur.accentColor()),
                strOr(p, "density", cur.density()),
                boolOr(p, "sidebarCollapsed", cur.sidebarCollapsed())
        );
    }

    private RegionalSettings mergeRegional(RegionalSettings cur, JsonNode p) {
        rejectUnknownFields(p, Set.of("timezone", "dateFormat", "timeFormat", "firstDayOfWeek", "language"));
        return new RegionalSettings(
                strOr(p, "timezone", cur.timezone()),
                strOr(p, "dateFormat", cur.dateFormat()),
                strOr(p, "timeFormat", cur.timeFormat()),
                strOr(p, "firstDayOfWeek", cur.firstDayOfWeek()),
                strOr(p, "language", cur.language())
        );
    }

    private GeneralSettings mergeGeneral(GeneralSettings cur, JsonNode p) {
        rejectUnknownFields(p, Set.of("confirmBeforeDelete", "showOnboarding", "defaultLandingPage"));
        return new GeneralSettings(
                boolOr(p, "confirmBeforeDelete", cur.confirmBeforeDelete()),
                boolOr(p, "showOnboarding", cur.showOnboarding()),
                strOr(p, "defaultLandingPage", cur.defaultLandingPage())
        );
    }

    private NotificationSettings mergeNotifications(NotificationSettings cur, JsonNode p) {
        rejectUnknownFields(p, Set.of(
                "enabled", "soundEnabled", "reminderNotifications",
                "upcomingCommitmentNotifications", "defaultReminderLeadMinutes",
                "missedReminderPolicy", "missedReminderGraceMinutes",
                "genericNotificationText", "autoTaskReminders", "autoCommitmentReminders"));
        return new NotificationSettings(
                boolOr(p, "enabled", cur.enabled()),
                boolOr(p, "soundEnabled", cur.soundEnabled()),
                boolOr(p, "reminderNotifications", cur.reminderNotifications()),
                boolOr(p, "upcomingCommitmentNotifications", cur.upcomingCommitmentNotifications()),
                intOr(p, "defaultReminderLeadMinutes", cur.defaultReminderLeadMinutes()),
                strOr(p, "missedReminderPolicy", cur.missedReminderPolicy()),
                intOr(p, "missedReminderGraceMinutes", cur.missedReminderGraceMinutes()),
                boolOr(p, "genericNotificationText", cur.genericNotificationText()),
                boolOr(p, "autoTaskReminders", cur.autoTaskReminders()),
                boolOr(p, "autoCommitmentReminders", cur.autoCommitmentReminders())
        );
    }

    private ProductivitySettings mergeProductivity(ProductivitySettings cur, JsonNode p) {
        rejectUnknownFields(p, Set.of(
                "defaultTaskDurationMinutes", "workingStartTime", "workingEndTime",
                "workingDays", "dailyPlanningDurationMinutes", "defaultTaskPriority"));
        return new ProductivitySettings(
                intOr(p, "defaultTaskDurationMinutes", cur.defaultTaskDurationMinutes()),
                strOr(p, "workingStartTime", cur.workingStartTime()),
                strOr(p, "workingEndTime", cur.workingEndTime()),
                stringListOr(p, "workingDays", cur.workingDays()),
                intOr(p, "dailyPlanningDurationMinutes", cur.dailyPlanningDurationMinutes()),
                strOr(p, "defaultTaskPriority", cur.defaultTaskPriority())
        );
    }

    private AiSettings mergeAi(AiSettings cur, JsonNode p) {
        rejectUnknownFields(p, Set.of("enabled", "provider", "ollamaEndpoint", "model", "timeoutSeconds"));
        return new AiSettings(
                boolOr(p, "enabled", cur.enabled()),
                strOr(p, "provider", cur.provider()),
                strOr(p, "ollamaEndpoint", cur.ollamaEndpoint()),
                strOr(p, "model", cur.model()),
                intOr(p, "timeoutSeconds", cur.timeoutSeconds())
        );
    }

    private BackupSettings mergeBackup(BackupSettings cur, JsonNode p) {
        rejectUnknownFields(p, Set.of("autoBackupEnabled", "schedule", "maxBackups", "retentionDays", "destinationDir"));
        return new BackupSettings(
                boolOr(p, "autoBackupEnabled", cur.autoBackupEnabled()),
                strOr(p, "schedule", cur.schedule()),
                intOr(p, "maxBackups", cur.maxBackups()),
                intOr(p, "retentionDays", cur.retentionDays()),
                strOr(p, "destinationDir", cur.destinationDir())
        );
    }

    private static void rejectUnknownFields(JsonNode node, Set<String> allowed) {
        var it = node.fieldNames();
        while (it.hasNext()) {
            String field = it.next();
            if (!allowed.contains(field)) {
                throw new DomainValidationException(
                        "Unsupported setting field",
                        "Field '" + field + "' is not supported in this settings category.");
            }
        }
    }

    private static String strOr(JsonNode p, String field, String fallback) {
        if (!p.has(field)) return fallback;
        JsonNode v = p.get(field);
        if (!v.isTextual()) {
            throw new DomainValidationException("Invalid field type", "Field '" + field + "' must be a string.");
        }
        return v.asText();
    }

    private static boolean boolOr(JsonNode p, String field, boolean fallback) {
        if (!p.has(field)) return fallback;
        JsonNode v = p.get(field);
        if (!v.isBoolean()) {
            throw new DomainValidationException("Invalid field type", "Field '" + field + "' must be a boolean.");
        }
        return v.asBoolean();
    }

    private static int intOr(JsonNode p, String field, int fallback) {
        if (!p.has(field)) return fallback;
        JsonNode v = p.get(field);
        if (!v.isIntegralNumber()) {
            throw new DomainValidationException("Invalid field type", "Field '" + field + "' must be an integer.");
        }
        return v.asInt();
    }

    private static List<String> stringListOr(JsonNode p, String field, List<String> fallback) {
        if (!p.has(field)) return fallback;
        JsonNode v = p.get(field);
        if (!v.isArray()) {
            throw new DomainValidationException("Invalid field type", "Field '" + field + "' must be a list of strings.");
        }
        List<String> list = new ArrayList<>();
        for (JsonNode elem : v) {
            if (!elem.isTextual()) {
                throw new DomainValidationException("Invalid field type", "Each item in '" + field + "' must be a string.");
            }
            list.add(elem.asText());
        }
        return list;
    }

    private <T> T readOrDefault(Map<String, String> raw, Category category, Class<T> type, T fallback) {
        String json = raw.get(category.storageKey().value());
        if (json == null || json.isBlank()) {
            return fallback;
        }
        try {
            return objectMapper.readValue(json, type);
        } catch (Exception e) {
            log.warn("Falling back to defaults for settings category={}: {}", category.slug(), e.getMessage());
            return fallback;
        }
    }
}
