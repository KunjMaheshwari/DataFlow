package com.dayflow.zero.reminders;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dayflow.zero.calendar.application.CalendarService;
import com.dayflow.zero.calendar.domain.CalendarEvent;
import com.dayflow.zero.calendar.domain.CalendarEventCategory;
import com.dayflow.zero.commitments.application.CommitmentService;
import com.dayflow.zero.commitments.domain.Commitment;
import com.dayflow.zero.commitments.domain.CommitmentType;
import com.dayflow.zero.common.DomainConflictException;
import com.dayflow.zero.common.ResourceNotFoundException;
import com.dayflow.zero.reminders.application.ReminderDeliveryService;
import com.dayflow.zero.reminders.application.ReminderRecoveryService;
import com.dayflow.zero.reminders.application.ReminderScheduler;
import com.dayflow.zero.reminders.application.ReminderService;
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
import com.dayflow.zero.tasks.domain.TaskPriority;
import com.dayflow.zero.tasks.domain.TaskStatus;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "dayflow.reminders.scheduler.enabled=false"
        }
)
@ActiveProfiles("test")
class CalendarAndReminderIntegrationTest {

    static class MutableClock extends Clock {
        private final AtomicReference<Instant> current = new AtomicReference<>(Instant.parse("2026-07-01T10:00:00Z"));

        void set(Instant instant) {
            current.set(instant);
        }

        void advance(Duration d) {
            current.updateAndGet(i -> i.plus(d));
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return current.get();
        }
    }

    static class TestNotificationAdapter implements NotificationAdapter {
        final AtomicBoolean failNext = new AtomicBoolean(false);
        final AtomicReference<String> permission = new AtomicReference<>("granted");

        @Override
        public DeliveryOutcome deliver(DeliveryPayload payload) {
            if (failNext.get()) {
                return DeliveryOutcome.failure("Simulated OS notification failure");
            }
            return DeliveryOutcome.success(true);
        }

        @Override
        public String adapterName() {
            return "test-local-adapter";
        }

        @Override
        public boolean isNativeAvailable() {
            return true;
        }

        @Override
        public String permissionState() {
            return permission.get();
        }

        @Override
        public void updateNativeState(boolean nativeAvailable, String permissionState) {
            if (permissionState != null) permission.set(permissionState);
        }
    }

    @TestConfiguration
    static class TestClockConfig {
        @Bean
        @Primary
        MutableClock mutableClock() {
            return new MutableClock();
        }

        @Bean
        @Primary
        TestNotificationAdapter testNotificationAdapter() {
            return new TestNotificationAdapter();
        }
    }

    private static final Path TEMP_DATA_DIR;

    static {
        try {
            TEMP_DATA_DIR = Files.createTempDirectory("dayflow-phase7-test-");
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    @DynamicPropertySource
    static void registerProps(DynamicPropertyRegistry registry) {
        registry.add("dayflow.data-dir", () -> TEMP_DATA_DIR.toAbsolutePath().toString());
    }

    @Autowired MutableClock clock;
    @Autowired TestNotificationAdapter adapter;
    @Autowired CalendarService calendarService;
    @Autowired TaskService taskService;
    @Autowired CommitmentService commitmentService;
    @Autowired ReminderService reminderService;
    @Autowired ReminderScheduler reminderScheduler;
    @Autowired ReminderRecoveryService recoveryService;
    @Autowired ReminderDeliveryService deliveryService;
    @Autowired ReminderRepository reminderRepository;
    @Autowired SettingsService settingsService;
    @Autowired ObjectMapper objectMapper;

    @BeforeEach
    void resetState() {
        clock.set(Instant.parse("2026-07-01T10:00:00Z"));
        adapter.failNext.set(false);
    }

    @Test
    void shouldAggregateUnifiedCalendarWithoutDuplicatesAndManagePersonalEvents() {
        Instant from = Instant.parse("2026-07-01T00:00:00Z");
        Instant to = Instant.parse("2026-07-31T23:59:59Z");

        CalendarEvent ev = calendarService.createEvent(new CalendarService.CreateEventCommand(
                "Family Dinner",
                "At parents' house",
                Instant.parse("2026-07-10T18:00:00Z"),
                Instant.parse("2026-07-10T20:00:00Z"),
                false,
                "UTC",
                "Home",
                "Family",
                "#2563EB"
        ));

        // Task with startAt AND dueAt on the SAME day -> should appear once (not duplicated)
        var sameDayTask = taskService.createTask(new TaskService.CreateTaskCommand(
                "Same-Day Task", "", TaskPriority.HIGH,
                Instant.parse("2026-07-12T17:00:00Z"),
                Instant.parse("2026-07-12T14:00:00Z"),
                60, null, null, null, null, null
        ));

        Commitment interview = commitmentService.create(new CommitmentService.CreateCommitmentCommand(
                "Principal Engineer Interview", "", CommitmentType.INTERVIEW, "URGENT",
                null, null, Instant.parse("2026-07-15T10:00:00Z"),
                Instant.parse("2026-07-15T10:00:00Z"), Instant.parse("2026-07-15T11:00:00Z"),
                null, null, "", false, null
        ));

        var unified = calendarService.getUnifiedCalendar(
                from, to, "UTC", Set.of(), null, true, null, 200);

        assertThat(unified.entries()).anyMatch(e -> e.sourceEntityId().equals(ev.id())
                && e.category() == CalendarEventCategory.PERSONAL_EVENT);
        assertThat(unified.entries().stream()
                .filter(e -> e.sourceEntityId().equals(sameDayTask.task().id())).count())
                .isEqualTo(1L);
        assertThat(unified.entries()).anyMatch(e -> e.sourceEntityId().equals(interview.id())
                && e.category() == CalendarEventCategory.INTERVIEW);

        // Update & delete event
        CalendarEvent updated = calendarService.updateEvent(ev.id(), new CalendarService.UpdateEventCommand(
                "Family Celebration", null, null, null, null, null, "Downtown", null, null));
        assertThat(updated.title()).isEqualTo("Family Celebration");
        calendarService.deleteEvent(ev.id());
        assertThatThrownBy(() -> calendarService.getEvent(ev.id()))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void shouldDeliverDueRemindersPreventDuplicatesSupportSnoozeDismissRecurrenceAndOrphanCleanup() {
        var task = taskService.createTask(new TaskService.CreateTaskCommand(
                "Submit Tax Return", "Annual filing", TaskPriority.URGENT,
                Instant.parse("2026-07-02T12:00:00Z"), null, null, null, null, null, null, null
        )).task();

        Instant remindAt = Instant.parse("2026-07-01T11:00:00Z");
        Reminder r = reminderService.create(new ReminderService.CreateReminderCommand(
                "Tax Return Reminder",
                "Due tomorrow",
                ReminderSourceType.TASK_DEADLINE,
                task.id(),
                remindAt,
                "UTC",
                ScheduleKind.WALL_CLOCK,
                DeliveryChannel.BOTH,
                RecurrenceFrequency.DAILY,
                1
        ));

        // Duplicate prevention
        assertThatThrownBy(() -> reminderService.create(new ReminderService.CreateReminderCommand(
                "Duplicate", "", ReminderSourceType.TASK_DEADLINE, task.id(), remindAt,
                "UTC", ScheduleKind.FIXED_INSTANT, DeliveryChannel.BOTH, null, 1
        ))).isInstanceOf(DomainConflictException.class);

        // Not due yet at 10:00
        assertThat(reminderScheduler.processDueReminders()).isEqualTo(0);

        // Advance clock to 11:00 -> delivers exactly once + schedules next daily occurrence
        clock.set(Instant.parse("2026-07-01T11:00:05Z"));
        assertThat(reminderScheduler.processDueReminders()).isEqualTo(1);
        assertThat(reminderScheduler.processDueReminders()).isEqualTo(0); // no duplicate delivery

        Reminder afterDelivery = reminderService.getById(r.id());
        assertThat(afterDelivery.status()).isEqualTo(ReminderStatus.DELIVERED);
        assertThat(afterDelivery.deliveredAt()).isNotNull();

        List<Reminder> taskReminders = reminderService.list(null, ReminderSourceType.TASK_DEADLINE, task.id(), false, 20);
        assertThat(taskReminders).anyMatch(x -> x.status() == ReminderStatus.SCHEDULED
                && x.scheduledAt().equals(Instant.parse("2026-07-02T11:00:00Z")));

        // Notification center entry created, can be marked read & dismissed
        List<AppNotification> notifs = reminderService.listNotifications(AppNotification.NotificationStatus.UNREAD, false, false, 50);
        AppNotification notif = notifs.stream().filter(n -> r.id().equals(n.reminderId())).findFirst().orElseThrow();
        assertThat(reminderService.markNotificationRead(notif.id()).status()).isEqualTo(AppNotification.NotificationStatus.READ);
        assertThat(reminderService.dismissNotification(notif.id()).status()).isEqualTo(AppNotification.NotificationStatus.DISMISSED);

        // Snooze & dismiss: dismissing reminder must NOT complete the source task
        Reminder nextOcc = taskReminders.stream().filter(x -> x.status() == ReminderStatus.SCHEDULED).findFirst().orElseThrow();
        Reminder snoozed = reminderService.snooze(nextOcc.id(), null, 30);
        assertThat(snoozed.status()).isEqualTo(ReminderStatus.SNOOZED);
        Reminder dismissed = reminderService.dismiss(nextOcc.id());
        assertThat(dismissed.status()).isEqualTo(ReminderStatus.DISMISSED);
        assertThat(taskService.getTaskDetails(task.id()).task().status()).isEqualTo(TaskStatus.TODO);

        // Orphan cleanup: create another reminder for task, then delete task -> reminder auto-cancelled
        Reminder orphanCheck = reminderService.create(new ReminderService.CreateReminderCommand(
                "Orphan test", "", ReminderSourceType.TASK, task.id(),
                Instant.parse("2026-07-05T10:00:00Z"), "UTC", ScheduleKind.FIXED_INSTANT,
                DeliveryChannel.BOTH, null, 1
        ));
        taskService.deleteTask(task.id());
        assertThat(reminderService.getById(orphanCheck.id()).status()).isEqualTo(ReminderStatus.CANCELLED);
    }

    @Test
    void shouldHandleRetriesRecoveryMissedPolicyAndPrivacyMode() throws Exception {
        // 1. Retry backoff -> FAILED after maxAttempts (3)
        adapter.failNext.set(true);
        Reminder failing = reminderService.create(new ReminderService.CreateReminderCommand(
                "Flaky Reminder", "Sensitive medical note", ReminderSourceType.CUSTOM, null,
                Instant.parse("2026-07-01T10:05:00Z"), "UTC", ScheduleKind.FIXED_INSTANT,
                DeliveryChannel.BOTH, null, 1
        ));
        clock.set(Instant.parse("2026-07-01T10:06:00Z"));
        reminderScheduler.processDueReminders();
        Reminder after1 = reminderService.getById(failing.id());
        assertThat(after1.status()).isEqualTo(ReminderStatus.SNOOZED);
        assertThat(after1.attempts()).isEqualTo(1);

        clock.advance(Duration.ofMinutes(2));
        reminderScheduler.processDueReminders();
        assertThat(reminderService.getById(failing.id()).attempts()).isEqualTo(2);

        clock.advance(Duration.ofMinutes(6));
        reminderScheduler.processDueReminders();
        Reminder failed = reminderService.getById(failing.id());
        assertThat(failed.status()).isEqualTo(ReminderStatus.FAILED);
        assertThat(failed.attempts()).isEqualTo(3);

        // 2. Missed reminder recovery (default grace = 60 min): 3h overdue dismissed, 10m overdue kept
        adapter.failNext.set(false);
        clock.set(Instant.parse("2026-07-01T15:00:00Z"));
        Reminder stale = reminderService.create(new ReminderService.CreateReminderCommand(
                "Stale Missed", "", ReminderSourceType.CUSTOM, null,
                Instant.parse("2026-07-01T11:00:00Z"), "UTC", ScheduleKind.FIXED_INSTANT,
                DeliveryChannel.BOTH, null, 1
        ));
        Reminder recent = reminderService.create(new ReminderService.CreateReminderCommand(
                "Recent Missed", "", ReminderSourceType.CUSTOM, null,
                Instant.parse("2026-07-01T14:50:00Z"), "UTC", ScheduleKind.FIXED_INSTANT,
                DeliveryChannel.BOTH, null, 1
        ));
        var summary = recoveryService.recoverOnStartup();
        assertThat(summary.dismissedStale()).isGreaterThanOrEqualTo(1);
        assertThat(reminderService.getById(stale.id()).status()).isEqualTo(ReminderStatus.DISMISSED);
        assertThat(reminderService.getById(recent.id()).status()).isEqualTo(ReminderStatus.SCHEDULED);

        // 3. Privacy mode masks sensitive title/body in notification center
        settingsService.patchCategory(
                ApplicationSettings.Category.NOTIFICATIONS,
                objectMapper.readTree("{\"genericNotificationText\":true,\"autoCommitmentReminders\":true}"));

        Commitment bill = commitmentService.create(new CommitmentService.CreateCommitmentCommand(
                "Confidential Bill", "", CommitmentType.BILL_PAYMENT, "HIGH",
                BigDecimal.valueOf(99.50), "USD",
                Instant.parse("2026-07-01T15:20:00Z"), null, null, null, null, "", false, null
        ));
        // Auto-reminder created for commitment
        List<Reminder> billRems = reminderService.list(null, ReminderSourceType.COMMITMENT, bill.id(), false, 10);
        assertThat(billRems).hasSize(1);

        clock.set(Instant.parse("2026-07-01T15:25:00Z"));
        reminderScheduler.processDueReminders();
        List<AppNotification> allNotifs = reminderService.listNotifications(null, true, false, 50);
        assertThat(allNotifs).anyMatch(n -> billRems.get(0).id().equals(n.reminderId())
                && n.title().equals("DayFlow Zero Reminder"));
    }
}
