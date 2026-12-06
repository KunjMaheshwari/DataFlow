package com.dayflow.zero.reminders.application;

import com.dayflow.zero.calendar.application.CalendarService;
import com.dayflow.zero.commitments.application.CommitmentService;
import com.dayflow.zero.common.DomainConflictException;
import com.dayflow.zero.common.DomainValidationException;
import com.dayflow.zero.common.ResourceNotFoundException;
import com.dayflow.zero.common.TimeAndIdConfiguration;
import com.dayflow.zero.common.events.DomainEntityEvents;
import com.dayflow.zero.reminders.domain.AppNotification;
import com.dayflow.zero.reminders.domain.DeliveryChannel;
import com.dayflow.zero.reminders.domain.Reminder;
import com.dayflow.zero.reminders.domain.ReminderSourceType;
import com.dayflow.zero.reminders.domain.ReminderStatus;
import com.dayflow.zero.reminders.domain.ScheduleKind;
import com.dayflow.zero.reminders.infrastructure.NotificationAdapter;
import com.dayflow.zero.reminders.infrastructure.ReminderRepository;
import com.dayflow.zero.system.application.SettingsService;
import com.dayflow.zero.system.domain.ApplicationSettings;
import com.dayflow.zero.tasks.application.TaskService;
import com.dayflow.zero.tasks.domain.RecurrenceFrequency;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ReminderService {

    private static final Logger log = LoggerFactory.getLogger(ReminderService.class);

    public record CreateReminderCommand(
            String title,
            String message,
            ReminderSourceType sourceType,
            String sourceEntityId,
            Instant scheduledAt,
            String timezone,
            ScheduleKind scheduleKind,
            DeliveryChannel deliveryChannel,
            RecurrenceFrequency repeatFrequency,
            Integer repeatInterval
    ) {}

    public record UpdateReminderCommand(
            String title,
            String message,
            Instant scheduledAt,
            String timezone,
            ScheduleKind scheduleKind,
            DeliveryChannel deliveryChannel,
            RecurrenceFrequency repeatFrequency,
            Integer repeatInterval,
            Boolean repeatActive
    ) {}

    private final ReminderRepository repository;
    private final TaskService taskService;
    private final CommitmentService commitmentService;
    private final CalendarService calendarService;
    private final SettingsService settingsService;
    private final NotificationAdapter notificationAdapter;
    private final Clock clock;
    private final ApplicationEventPublisher eventPublisher;

    @Autowired
    public ReminderService(
            ReminderRepository repository,
            TaskService taskService,
            CommitmentService commitmentService,
            CalendarService calendarService,
            SettingsService settingsService,
            NotificationAdapter notificationAdapter,
            Clock clock,
            ApplicationEventPublisher eventPublisher) {
        this.repository = repository;
        this.taskService = taskService;
        this.commitmentService = commitmentService;
        this.calendarService = calendarService;
        this.settingsService = settingsService;
        this.notificationAdapter = notificationAdapter;
        this.clock = clock;
        this.eventPublisher = eventPublisher;
    }

    public ReminderService(
            ReminderRepository repository,
            TaskService taskService,
            CommitmentService commitmentService,
            CalendarService calendarService,
            SettingsService settingsService,
            NotificationAdapter notificationAdapter,
            Clock clock) {
        this(repository, taskService, commitmentService, calendarService, settingsService, notificationAdapter, clock, e -> {});
    }

    @Transactional
    public Reminder create(CreateReminderCommand cmd) {
        String title = Reminder.validateTitle(cmd.title());
        String message = Reminder.validateMessage(cmd.message());
        ReminderSourceType sourceType = cmd.sourceType() != null ? cmd.sourceType() : ReminderSourceType.CUSTOM;
        if (cmd.scheduledAt() == null) {
            throw new DomainValidationException("Missing reminder time", "Field 'scheduledAt' is required.");
        }
        String tz = Reminder.validateTimezone(cmd.timezone());
        ScheduleKind kind = cmd.scheduleKind() != null ? cmd.scheduleKind() : ScheduleKind.FIXED_INSTANT;
        DeliveryChannel channel = cmd.deliveryChannel() != null ? cmd.deliveryChannel() : DeliveryChannel.BOTH;
        int interval = Reminder.validateInterval(cmd.repeatInterval());

        validateSourceReference(sourceType, cmd.sourceEntityId());

        if (repository.existsActiveDuplicate(sourceType, cmd.sourceEntityId(), cmd.scheduledAt())) {
            throw new DomainConflictException(
                    "Duplicate reminder",
                    "An active reminder for this item at the same scheduled time already exists.");
        }

        Instant now = clock.instant();
        String id = TimeAndIdConfiguration.newEntityId();
        Reminder reminder = new Reminder(
                id,
                title,
                message,
                sourceType,
                cmd.sourceEntityId(),
                cmd.scheduledAt(),
                tz,
                kind,
                ReminderStatus.SCHEDULED,
                ReminderStatus.SCHEDULED.deriveEffective(cmd.scheduledAt(), null, now),
                channel,
                cmd.repeatFrequency(),
                interval,
                cmd.repeatFrequency() != null,
                0,
                3,
                null,
                null,
                null,
                null,
                null,
                null,
                now,
                now
        );
        repository.insert(reminder);
        publishReminderSearchUpsert(reminder);
        log.info("Scheduled reminder (id={}, sourceType={}, scheduledAt={})", id, sourceType, cmd.scheduledAt());
        return reminder;
    }

    @Transactional(readOnly = true)
    public List<Reminder> list(
            ReminderStatus status,
            ReminderSourceType sourceType,
            String sourceEntityId,
            boolean includeTerminal,
            int limit) {
        return repository.list(status, sourceType, sourceEntityId, includeTerminal, limit, clock.instant());
    }

    @Transactional(readOnly = true)
    public List<Reminder> listAllPage(int limit, int offset) {
        return repository.listAllPage(limit, offset, clock.instant());
    }

    @Transactional(readOnly = true)
    public Reminder getById(String id) {
        TimeAndIdConfiguration.requireValidId(id, "id");
        return repository.findById(id, clock.instant())
                .orElseThrow(() -> new ResourceNotFoundException("Reminder", id));
    }

    @Transactional
    public Reminder update(String id, UpdateReminderCommand cmd) {
        Reminder cur = getById(id);
        if (cur.status().isTerminal()) {
            throw new DomainConflictException(
                    "Reminder is finalized",
                    "Cannot edit a " + cur.status().name().toLowerCase() + " reminder.");
        }
        String title = cmd.title() != null ? Reminder.validateTitle(cmd.title()) : cur.title();
        String message = cmd.message() != null ? Reminder.validateMessage(cmd.message()) : cur.message();
        Instant scheduledAt = cmd.scheduledAt() != null ? cmd.scheduledAt() : cur.scheduledAt();
        String tz = cmd.timezone() != null ? Reminder.validateTimezone(cmd.timezone()) : cur.timezone();
        ScheduleKind kind = cmd.scheduleKind() != null ? cmd.scheduleKind() : cur.scheduleKind();
        DeliveryChannel channel = cmd.deliveryChannel() != null ? cmd.deliveryChannel() : cur.deliveryChannel();
        RecurrenceFrequency freq = cmd.repeatFrequency() != null ? cmd.repeatFrequency() : cur.repeatFrequency();
        int interval = cmd.repeatInterval() != null ? Reminder.validateInterval(cmd.repeatInterval()) : cur.repeatInterval();
        boolean repeatActive = cmd.repeatActive() != null ? (cmd.repeatActive() && freq != null) : cur.repeatActive();

        Instant now = clock.instant();
        ReminderStatus nextStatus = cur.status();
        Instant snoozedUntil = cur.snoozedUntil();
        if (cmd.scheduledAt() != null && !cmd.scheduledAt().equals(cur.scheduledAt())) {
            nextStatus = ReminderStatus.SCHEDULED;
            snoozedUntil = null;
        }

        Reminder updated = new Reminder(
                cur.id(), title, message, cur.sourceType(), cur.sourceEntityId(),
                scheduledAt, tz, kind, nextStatus,
                nextStatus.deriveEffective(scheduledAt, snoozedUntil, now),
                channel, freq, interval, repeatActive,
                cur.attempts(), cur.maxAttempts(), cur.lastAttemptAt(), cur.lastError(),
                cur.deliveredAt(), cur.dismissedAt(), snoozedUntil, null,
                cur.createdAt(), now
        );
        repository.update(updated);
        publishReminderSearchUpsert(updated);
        return updated;
    }

    @Transactional
    public Reminder snooze(String id, Instant snoozeUntil, Integer snoozeMinutes) {
        Reminder cur = getById(id);
        if (cur.status() == ReminderStatus.CANCELLED) {
            throw new DomainConflictException("Cannot snooze cancelled reminder", "Cancelled reminders cannot be snoozed.");
        }
        Instant now = clock.instant();
        Instant target = snoozeUntil;
        if (target == null && snoozeMinutes != null) {
            if (snoozeMinutes < 1 || snoozeMinutes > 43200) {
                throw new DomainValidationException(
                        "Invalid snooze duration",
                        "Snooze duration must be between 1 minute and 30 days.");
            }
            target = now.plus(Duration.ofMinutes(snoozeMinutes));
        }
        if (target == null || !target.isAfter(now)) {
            throw new DomainValidationException(
                    "Invalid snooze time",
                    "Snooze time must be in the future.");
        }

        Reminder snoozed = new Reminder(
                cur.id(), cur.title(), cur.message(), cur.sourceType(), cur.sourceEntityId(),
                cur.scheduledAt(), cur.timezone(), cur.scheduleKind(),
                ReminderStatus.SNOOZED,
                ReminderStatus.SNOOZED.deriveEffective(cur.scheduledAt(), target, now),
                cur.deliveryChannel(), cur.repeatFrequency(), cur.repeatInterval(), cur.repeatActive(),
                0, cur.maxAttempts(), cur.lastAttemptAt(), null,
                cur.deliveredAt(), null, target, null,
                cur.createdAt(), now
        );
        repository.update(snoozed);
        publishReminderSearchUpsert(snoozed);
        log.info("Snoozed reminder (id={}, until={})", id, target);
        return snoozed;
    }

    /**
     * Dismisses a reminder without modifying or completing its source task or commitment.
     */
    @Transactional
    public Reminder dismiss(String id) {
        Reminder cur = getById(id);
        Instant now = clock.instant();
        Reminder dismissed = new Reminder(
                cur.id(), cur.title(), cur.message(), cur.sourceType(), cur.sourceEntityId(),
                cur.scheduledAt(), cur.timezone(), cur.scheduleKind(),
                ReminderStatus.DISMISSED, ReminderStatus.EffectiveStatus.DISMISSED,
                cur.deliveryChannel(), cur.repeatFrequency(), cur.repeatInterval(), false,
                cur.attempts(), cur.maxAttempts(), cur.lastAttemptAt(), cur.lastError(),
                cur.deliveredAt(), now, null, null,
                cur.createdAt(), now
        );
        repository.update(dismissed);
        publishReminderSearchUpsert(dismissed);
        log.info("Dismissed reminder (id={})", id);
        return dismissed;
    }

    @Transactional
    public Reminder cancel(String id) {
        Reminder cur = getById(id);
        Instant now = clock.instant();
        Reminder cancelled = new Reminder(
                cur.id(), cur.title(), cur.message(), cur.sourceType(), cur.sourceEntityId(),
                cur.scheduledAt(), cur.timezone(), cur.scheduleKind(),
                ReminderStatus.CANCELLED, ReminderStatus.EffectiveStatus.CANCELLED,
                cur.deliveryChannel(), cur.repeatFrequency(), cur.repeatInterval(), false,
                cur.attempts(), cur.maxAttempts(), cur.lastAttemptAt(), cur.lastError(),
                cur.deliveredAt(), cur.dismissedAt(), null, null,
                cur.createdAt(), now
        );
        repository.update(cancelled);
        publishReminderSearchUpsert(cancelled);
        log.info("Cancelled reminder (id={})", id);
        return cancelled;
    }

    private void publishReminderSearchUpsert(Reminder r) {
        eventPublisher.publishEvent(new DomainEntityEvents.SearchIndexUpsertEvent(
                "REMINDER", r.id(), r.title(), r.message(),
                r.sourceType().name(), r.sourceType().name(), r.effectiveStatus().name(),
                r.scheduledAt().toString().substring(0, 10),
                r.status().isTerminal(), "calendar"));
    }

    /* Notification Center */
    @Transactional(readOnly = true)
    public List<AppNotification> listNotifications(
            AppNotification.NotificationStatus status,
            boolean includeDismissed,
            boolean pendingNativeOnly,
            int limit) {
        return repository.listNotifications(status, includeDismissed, pendingNativeOnly, limit);
    }

    @Transactional
    public AppNotification markNotificationRead(String id) {
        TimeAndIdConfiguration.requireValidId(id, "id");
        repository.findNotificationById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Notification", id));
        repository.updateNotificationStatus(id, AppNotification.NotificationStatus.READ, clock.instant(), null);
        return repository.findNotificationById(id).orElseThrow();
    }

    @Transactional
    public AppNotification dismissNotification(String id) {
        TimeAndIdConfiguration.requireValidId(id, "id");
        Instant now = clock.instant();
        repository.findNotificationById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Notification", id));
        repository.updateNotificationStatus(id, AppNotification.NotificationStatus.DISMISSED, now, now);
        return repository.findNotificationById(id).orElseThrow();
    }

    @Transactional
    public void markNativeDelivered(String id) {
        TimeAndIdConfiguration.requireValidId(id, "id");
        repository.findNotificationById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Notification", id));
        repository.markNativeDelivered(id);
    }

    public void reportNativePermission(boolean nativeAvailable, String permissionState) {
        notificationAdapter.updateNativeState(nativeAvailable, permissionState);
    }

    /* Cross-module transactional lifecycle listeners (keeps module graph strictly acyclic) */
    @EventListener
    public void onSourceEntityDeleted(DomainEntityEvents.SourceEntityDeletedEvent event) {
        if (event == null || event.sourceEntityId() == null) return;
        ReminderSourceType type = ReminderSourceType.parse(event.sourceType());
        Instant now = clock.instant();
        int cancelled = repository.cancelBySource(type, event.sourceEntityId(), now);
        if (cancelled > 0) {
            List<Reminder> cancelledReminders = repository.list(
                    ReminderStatus.CANCELLED, type, event.sourceEntityId(), true, 200, now);
            for (Reminder r : cancelledReminders) {
                publishReminderSearchUpsert(r);
            }
            log.info("Cancelled {} orphan reminder(s) for deleted {} (id={})",
                    cancelled, type, event.sourceEntityId());
        }
    }

    @EventListener
    public void onSourceEntityCreated(DomainEntityEvents.SourceEntityCreatedEvent event) {
        if (event == null || event.dueAt() == null || event.sourceEntityId() == null) return;
        ApplicationSettings.NotificationSettings prefs = settingsService.getAllSettings().notifications();
        if (!prefs.enabled()) return;

        boolean shouldAutoCreate = ("TASK_DEADLINE".equals(event.sourceType()) && prefs.autoTaskReminders())
                || ("COMMITMENT".equals(event.sourceType()) && prefs.autoCommitmentReminders());
        if (!shouldAutoCreate) return;

        Instant leadTime = event.dueAt().minus(Duration.ofMinutes(prefs.defaultReminderLeadMinutes()));
        Instant now = clock.instant();
        if (!leadTime.isAfter(now)) {
            leadTime = event.dueAt().isAfter(now) ? event.dueAt() : now.plusSeconds(60);
        }
        ReminderSourceType type = ReminderSourceType.parse(event.sourceType());
        if (repository.existsActiveDuplicate(type, event.sourceEntityId(), leadTime)) {
            return;
        }
        String tz = settingsService.getAllSettings().regional().timezone();
        Reminder auto = new Reminder(
                TimeAndIdConfiguration.newEntityId(),
                event.title(),
                "Automatic reminder (" + prefs.defaultReminderLeadMinutes() + " min before)",
                type,
                event.sourceEntityId(),
                leadTime,
                tz,
                ScheduleKind.FIXED_INSTANT,
                ReminderStatus.SCHEDULED,
                ReminderStatus.EffectiveStatus.SCHEDULED,
                DeliveryChannel.BOTH,
                null,
                1,
                false,
                0,
                3,
                null,
                null,
                null,
                null,
                null,
                null,
                now,
                now
        );
        repository.insert(auto);
        publishReminderSearchUpsert(auto);
        log.info("Created automatic default reminder (id={}, sourceType={}, sourceId={})",
                auto.id(), type, event.sourceEntityId());
    }

    private void validateSourceReference(ReminderSourceType sourceType, String sourceEntityId) {
        if (sourceType == ReminderSourceType.CUSTOM) {
            return;
        }
        if (sourceEntityId == null || sourceEntityId.isBlank()) {
            throw new DomainValidationException(
                    "Missing source entity ID",
                    "Reminders of type " + sourceType + " require a valid sourceEntityId.");
        }
        switch (sourceType) {
            case TASK, TASK_DEADLINE -> taskService.getTaskDetails(sourceEntityId);
            case COMMITMENT -> commitmentService.getById(sourceEntityId);
            case CALENDAR_EVENT -> calendarService.getEvent(sourceEntityId);
            case CUSTOM -> {}
        }
    }
}
