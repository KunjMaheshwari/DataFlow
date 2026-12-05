package com.dayflow.zero.reminders.application;

import com.dayflow.zero.reminders.infrastructure.ReminderRepository;
import com.dayflow.zero.system.application.SettingsService;
import com.dayflow.zero.system.domain.ApplicationSettings;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Recovers interrupted reminder deliveries and applies the user's missed-reminder policy
 * on startup so restarts never drop active reminders or flood the user with stale alerts.
 */
@Service
public class ReminderRecoveryService {

    private static final Logger log = LoggerFactory.getLogger(ReminderRecoveryService.class);
    private static final Duration STALE_CLAIM_THRESHOLD = Duration.ofMinutes(2);

    public record RecoverySummary(int recoveredClaims, int dismissedStale) {}

    private final ReminderRepository repository;
    private final SettingsService settingsService;
    private final Clock clock;

    public ReminderRecoveryService(
            ReminderRepository repository,
            SettingsService settingsService,
            Clock clock) {
        this.repository = repository;
        this.settingsService = settingsService;
        this.clock = clock;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void onApplicationReady() {
        RecoverySummary summary = recoverOnStartup();
        if (summary.recoveredClaims() > 0 || summary.dismissedStale() > 0) {
            log.info("Startup reminder recovery complete: recoveredClaims={}, dismissedStale={}",
                    summary.recoveredClaims(), summary.dismissedStale());
        }
    }

    @Transactional
    public RecoverySummary recoverOnStartup() {
        Instant now = clock.instant();
        // 1. Recover any reminders left in PROCESSING from a prior crash/unclean shutdown
        int recovered = repository.recoverStuckProcessing(now, now);

        // 2. Apply missed-reminder policy
        ApplicationSettings.NotificationSettings prefs = settingsService.getAllSettings().notifications();
        int dismissedStale = 0;
        switch (prefs.missedReminderPolicy()) {
            case "mark_missed" -> dismissedStale = repository.dismissStaleOverdue(now, now);
            case "deliver_within_grace" -> {
                Instant cutoff = now.minus(Duration.ofMinutes(prefs.missedReminderGraceMinutes()));
                dismissedStale = repository.dismissStaleOverdue(cutoff, now);
            }
            case "deliver_all" -> dismissedStale = 0;
            default -> {
                Instant cutoff = now.minus(Duration.ofMinutes(60));
                dismissedStale = repository.dismissStaleOverdue(cutoff, now);
            }
        }
        return new RecoverySummary(recovered, dismissedStale);
    }

    @Transactional
    public int recoverStaleClaimsDuringRun() {
        Instant now = clock.instant();
        return repository.recoverStuckProcessing(now.minus(STALE_CLAIM_THRESHOLD), now);
    }
}
