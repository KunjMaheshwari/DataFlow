package com.dayflow.zero.reminders.application;

import com.dayflow.zero.common.TimeAndIdConfiguration;
import com.dayflow.zero.reminders.domain.AppNotification;
import com.dayflow.zero.reminders.domain.Reminder;
import com.dayflow.zero.reminders.domain.ReminderStatus;
import com.dayflow.zero.reminders.infrastructure.NotificationAdapter;
import com.dayflow.zero.reminders.infrastructure.ReminderRepository;
import com.dayflow.zero.system.application.SettingsService;
import com.dayflow.zero.system.domain.ApplicationSettings;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Coordinates transactional claiming, non-transactional external/native adapter delivery,
 * retry backoff, notification center persistence, and recurring reminder generation.
 */
@Service
public class ReminderDeliveryService {

    private static final Logger log = LoggerFactory.getLogger(ReminderDeliveryService.class);
    private static final int NOTIFICATION_RETENTION_LIMIT = 200;

    private final ReminderRepository repository;
    private final NotificationAdapter notificationAdapter;
    private final SettingsService settingsService;
    private final Clock clock;

    public ReminderDeliveryService(
            ReminderRepository repository,
            NotificationAdapter notificationAdapter,
            SettingsService settingsService,
            Clock clock) {
        this.repository = repository;
        this.notificationAdapter = notificationAdapter;
        this.settingsService = settingsService;
        this.clock = clock;
    }

    /**
     * Short transaction: atomically claims a bounded batch of due reminders as PROCESSING.
     */
    @Transactional
    public List<Reminder> claimDueBatch(int batchSize) {
        return repository.claimDueBatch(clock.instant(), batchSize);
    }

    /**
     * Invokes NotificationAdapter OUTSIDE any database transaction so SQLite locks are never
     * held during OS notification calls, then persists the outcome in a short transaction.
     */
    public boolean deliverClaimedReminder(Reminder claimed) {
        ApplicationSettings.NotificationSettings prefs = settingsService.getAllSettings().notifications();

        String displayTitle = prefs.genericNotificationText()
                ? "DayFlow Zero Reminder"
                : claimed.title();
        String displayBody = prefs.genericNotificationText()
                ? "You have an upcoming reminder in DayFlow Zero."
                : (claimed.message() != null && !claimed.message().isBlank()
                        ? claimed.message()
                        : "Scheduled reminder is now due.");

        NotificationAdapter.DeliveryOutcome outcome;
        try {
            outcome = notificationAdapter.deliver(new NotificationAdapter.DeliveryPayload(
                    claimed.id(),
                    displayTitle,
                    displayBody,
                    claimed.sourceType(),
                    claimed.sourceEntityId(),
                    prefs.soundEnabled()
            ));
        } catch (Exception ex) {
            log.warn("Notification adapter threw for reminder {}: {}", claimed.id(), ex.getMessage());
            outcome = NotificationAdapter.DeliveryOutcome.failure(ex.getMessage());
        }

        if (outcome.delivered()) {
            recordSuccess(claimed, displayTitle, displayBody, outcome.nativeDispatched());
            return true;
        } else {
            recordFailure(claimed, outcome.errorMessage());
            return false;
        }
    }

    @Transactional
    protected void recordSuccess(
            Reminder claimed,
            String displayTitle,
            String displayBody,
            boolean nativeDispatched) {
        Instant now = clock.instant();
        Reminder delivered = new Reminder(
                claimed.id(), claimed.title(), claimed.message(),
                claimed.sourceType(), claimed.sourceEntityId(),
                claimed.scheduledAt(), claimed.timezone(), claimed.scheduleKind(),
                ReminderStatus.DELIVERED, ReminderStatus.EffectiveStatus.DELIVERED,
                claimed.deliveryChannel(), claimed.repeatFrequency(), claimed.repeatInterval(), false,
                claimed.attempts() + 1, claimed.maxAttempts(), now, null,
                now, claimed.dismissedAt(), null, null,
                claimed.createdAt(), now
        );
        repository.update(delivered);

        AppNotification notification = new AppNotification(
                TimeAndIdConfiguration.newEntityId(),
                claimed.id(),
                displayTitle,
                displayBody,
                claimed.sourceType(),
                claimed.sourceEntityId(),
                AppNotification.NotificationStatus.UNREAD,
                nativeDispatched,
                now,
                null,
                null,
                now
        );
        repository.insertNotification(notification);
        repository.pruneOldNotifications(NOTIFICATION_RETENTION_LIMIT);

        // If recurring, schedule next deterministic occurrence while preserving this delivered record
        if (claimed.repeatActive() && claimed.repeatFrequency() != null) {
            Instant nextAt = Reminder.computeNextOccurrence(
                    claimed.scheduledAt(),
                    claimed.repeatFrequency(),
                    claimed.repeatInterval(),
                    claimed.timezone());
            // Ensure next occurrence advances strictly past now in case of catch-up
            while (!nextAt.isAfter(now)) {
                nextAt = Reminder.computeNextOccurrence(
                        nextAt, claimed.repeatFrequency(), claimed.repeatInterval(), claimed.timezone());
            }
            if (!repository.existsActiveDuplicate(claimed.sourceType(), claimed.sourceEntityId(), nextAt)) {
                Reminder next = new Reminder(
                        TimeAndIdConfiguration.newEntityId(),
                        claimed.title(),
                        claimed.message(),
                        claimed.sourceType(),
                        claimed.sourceEntityId(),
                        nextAt,
                        claimed.timezone(),
                        claimed.scheduleKind(),
                        ReminderStatus.SCHEDULED,
                        ReminderStatus.EffectiveStatus.SCHEDULED,
                        claimed.deliveryChannel(),
                        claimed.repeatFrequency(),
                        claimed.repeatInterval(),
                        true,
                        0,
                        claimed.maxAttempts(),
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        now,
                        now
                );
                repository.insert(next);
                log.info("Scheduled next recurring reminder (id={}, nextAt={})", next.id(), nextAt);
            }
        }
    }

    @Transactional
    protected void recordFailure(Reminder claimed, String errorMessage) {
        Instant now = clock.instant();
        int nextAttempts = claimed.attempts() + 1;
        String safeError = errorMessage != null && !errorMessage.isBlank()
                ? errorMessage.substring(0, Math.min(errorMessage.length(), 300))
                : "Delivery failed";

        if (nextAttempts >= claimed.maxAttempts()) {
            Reminder failed = new Reminder(
                    claimed.id(), claimed.title(), claimed.message(),
                    claimed.sourceType(), claimed.sourceEntityId(),
                    claimed.scheduledAt(), claimed.timezone(), claimed.scheduleKind(),
                    ReminderStatus.FAILED, ReminderStatus.EffectiveStatus.FAILED,
                    claimed.deliveryChannel(), claimed.repeatFrequency(), claimed.repeatInterval(), claimed.repeatActive(),
                    nextAttempts, claimed.maxAttempts(), now, safeError,
                    claimed.deliveredAt(), claimed.dismissedAt(), null, null,
                    claimed.createdAt(), now
            );
            repository.update(failed);
            log.warn("Reminder {} permanently marked FAILED after {} attempts", claimed.id(), nextAttempts);
        } else {
            // Bounded exponential backoff: 1 min, 5 min, 15 min
            long backoffMinutes = switch (nextAttempts) {
                case 1 -> 1L;
                case 2 -> 5L;
                default -> 15L;
            };
            Instant retryAt = now.plus(Duration.ofMinutes(backoffMinutes));
            Reminder retry = new Reminder(
                    claimed.id(), claimed.title(), claimed.message(),
                    claimed.sourceType(), claimed.sourceEntityId(),
                    claimed.scheduledAt(), claimed.timezone(), claimed.scheduleKind(),
                    ReminderStatus.SNOOZED, ReminderStatus.EffectiveStatus.SNOOZED,
                    claimed.deliveryChannel(), claimed.repeatFrequency(), claimed.repeatInterval(), claimed.repeatActive(),
                    nextAttempts, claimed.maxAttempts(), now, safeError,
                    claimed.deliveredAt(), claimed.dismissedAt(), retryAt, null,
                    claimed.createdAt(), now
            );
            repository.update(retry);
            log.info("Scheduled retry #{} for reminder {} at {}", nextAttempts, claimed.id(), retryAt);
        }
    }
}
