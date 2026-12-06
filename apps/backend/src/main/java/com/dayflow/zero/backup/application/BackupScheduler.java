package com.dayflow.zero.backup.application;

import com.dayflow.zero.system.application.SettingsService;
import com.dayflow.zero.system.domain.ApplicationSettings.BackupSettings;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Lightweight local scheduled backup runner respecting settings.backup schedule and retention policies.
 * Never makes network calls and never interrupts normal application operations.
 */
@Component
public class BackupScheduler {

    private static final Logger log = LoggerFactory.getLogger(BackupScheduler.class);

    private final BackupService backupService;
    private final SettingsService settingsService;
    private final Clock clock;

    public BackupScheduler(BackupService backupService, SettingsService settingsService, Clock clock) {
        this.backupService = backupService;
        this.settingsService = settingsService;
        this.clock = clock;
    }

    @Scheduled(fixedDelay = 3_600_000L, initialDelay = 120_000L)
    public void runScheduledBackupIfDue() {
        try {
            BackupSettings cfg = settingsService.getAllSettings().backup();
            if (!cfg.autoBackupEnabled() || "manual".equals(cfg.schedule())) {
                return;
            }
            Duration interval = "daily".equals(cfg.schedule()) ? Duration.ofHours(24) : Duration.ofDays(7);
            Instant now = clock.instant();

            Instant lastSuccess = backupService.listBackups().stream()
                    .filter(b -> "SUCCESS".equals(b.status()) && ("SCHEDULED".equals(b.triggerType()) || "MANUAL".equals(b.triggerType())))
                    .map(b -> b.createdAt())
                    .findFirst()
                    .orElse(null);

            if (lastSuccess == null || Duration.between(lastSuccess, now).compareTo(interval) >= 0) {
                backupService.createBackup("SCHEDULED", null, null);
                backupService.applyRetentionPolicy();
            }
        } catch (Exception ex) {
            log.warn("Scheduled local backup tick skipped safely: {}", ex.getMessage());
        }
    }
}
