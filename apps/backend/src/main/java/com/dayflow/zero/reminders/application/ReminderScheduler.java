package com.dayflow.zero.reminders.application;

import com.dayflow.zero.reminders.domain.Reminder;
import com.dayflow.zero.reminders.domain.ReminderDiagnostics;
import com.dayflow.zero.reminders.domain.ReminderStatus;
import com.dayflow.zero.reminders.infrastructure.NotificationAdapter;
import com.dayflow.zero.reminders.infrastructure.ReminderRepository;
import jakarta.annotation.PreDestroy;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * Lightweight, persistent local reminder scheduler.
 * Uses indexed SQLite queries, bounded batches, atomic PROCESSING claims,
 * single-flight concurrency guard, and graceful shutdown.
 */
@Service
public class ReminderScheduler {

    private static final Logger log = LoggerFactory.getLogger(ReminderScheduler.class);
    private static final int DEFAULT_BATCH_SIZE = 20;

    private final ReminderDeliveryService deliveryService;
    private final ReminderRecoveryService recoveryService;
    private final ReminderRepository repository;
    private final NotificationAdapter notificationAdapter;
    private final Clock clock;
    private final boolean enabled;

    private final AtomicBoolean running = new AtomicBoolean(false);
    private final AtomicBoolean shuttingDown = new AtomicBoolean(false);
    private final AtomicReference<Instant> lastRunAt = new AtomicReference<>(null);

    public ReminderScheduler(
            ReminderDeliveryService deliveryService,
            ReminderRecoveryService recoveryService,
            ReminderRepository repository,
            NotificationAdapter notificationAdapter,
            Clock clock,
            @Value("${dayflow.reminders.scheduler.enabled:true}") boolean enabled) {
        this.deliveryService = deliveryService;
        this.recoveryService = recoveryService;
        this.repository = repository;
        this.notificationAdapter = notificationAdapter;
        this.clock = clock;
        this.enabled = enabled;
    }

    @Scheduled(fixedDelayString = "${dayflow.reminders.scheduler.poll-ms:15000}", initialDelayString = "${dayflow.reminders.scheduler.initial-delay-ms:3000}")
    public void scheduledPoll() {
        if (!enabled || shuttingDown.get()) {
            return;
        }
        processDueReminders();
    }

    /**
     * Executes one bounded scheduler cycle. Safe to call directly in deterministic tests.
     *
     * @return number of reminders delivered in this cycle
     */
    public int processDueReminders() {
        if (shuttingDown.get()) {
            return 0;
        }
        if (!running.compareAndSet(false, true)) {
            return 0;
        }
        try {
            lastRunAt.set(clock.instant());
            recoveryService.recoverStaleClaimsDuringRun();

            List<Reminder> claimed = deliveryService.claimDueBatch(DEFAULT_BATCH_SIZE);
            int delivered = 0;
            for (Reminder r : claimed) {
                if (shuttingDown.get()) {
                    break;
                }
                if (deliveryService.deliverClaimedReminder(r)) {
                    delivered++;
                }
            }
            return delivered;
        } catch (Exception ex) {
            log.error("Reminder scheduler cycle failed", ex);
            return 0;
        } finally {
            running.set(false);
        }
    }

    public ReminderDiagnostics getDiagnostics() {
        Instant now = clock.instant();
        String status = shuttingDown.get() ? "SHUTTING_DOWN" : (enabled ? "RUNNING" : "PAUSED");
        return new ReminderDiagnostics(
                status,
                repository.countPending(),
                repository.countDue(now),
                repository.countByStatus(ReminderStatus.FAILED),
                repository.countUnreadNotifications(),
                lastRunAt.get(),
                notificationAdapter.adapterName(),
                notificationAdapter.isNativeAvailable(),
                notificationAdapter.permissionState()
        );
    }

    @PreDestroy
    public void shutdown() {
        shuttingDown.set(true);
        log.info("ReminderScheduler shutting down cleanly");
    }
}
