package com.dayflow.zero.dashboard.application;

import com.dayflow.zero.calendar.application.CalendarService;
import com.dayflow.zero.calendar.domain.CalendarEntry;
import com.dayflow.zero.commitments.application.CommitmentService;
import com.dayflow.zero.commitments.domain.Commitment;
import com.dayflow.zero.commitments.domain.CommitmentStatus;
import com.dayflow.zero.common.DomainValidationException;
import com.dayflow.zero.common.pagination.Pagination;
import com.dayflow.zero.dashboard.domain.DashboardModels.DailyCompletionPoint;
import com.dayflow.zero.dashboard.domain.DashboardModels.DailySummary;
import com.dayflow.zero.dashboard.domain.DashboardModels.DashboardOverview;
import com.dayflow.zero.dashboard.domain.DashboardModels.FocusItem;
import com.dayflow.zero.dashboard.domain.DashboardModels.InboxPreviewItem;
import com.dayflow.zero.dashboard.domain.DashboardModels.InboxSnapshot;
import com.dayflow.zero.dashboard.domain.DashboardModels.PersonalAdminPreviewItem;
import com.dayflow.zero.dashboard.domain.DashboardModels.PersonalAdminSnapshot;
import com.dayflow.zero.dashboard.domain.DashboardModels.ProductivityMetrics;
import com.dayflow.zero.dashboard.domain.DashboardModels.ReminderPreviewItem;
import com.dayflow.zero.dashboard.domain.DashboardModels.ReminderSnapshot;
import com.dayflow.zero.dashboard.domain.DashboardModels.SchedulePreviewItem;
import com.dayflow.zero.dashboard.domain.DashboardModels.TodayDashboardView;
import com.dayflow.zero.dashboard.domain.DashboardModels.UpcomingCommitmentItem;
import com.dayflow.zero.dashboard.domain.DashboardModels.UpcomingDashboardView;
import com.dayflow.zero.inbox.application.InboxService;
import com.dayflow.zero.inbox.domain.InboxItem;
import com.dayflow.zero.inbox.domain.InboxOverview;
import com.dayflow.zero.personaladmin.application.PersonalAdminService;
import com.dayflow.zero.profile.application.ProfileService;
import com.dayflow.zero.reminders.application.ReminderScheduler;
import com.dayflow.zero.reminders.application.ReminderService;
import com.dayflow.zero.reminders.domain.Reminder;
import com.dayflow.zero.reminders.domain.ReminderDiagnostics;
import com.dayflow.zero.system.application.SettingsService;
import com.dayflow.zero.tasks.application.TaskService;
import com.dayflow.zero.tasks.domain.Task;
import com.dayflow.zero.tasks.domain.TaskStatus;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.TextStyle;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Read-only aggregation service for the DayFlow Zero Dashboard & Productivity Overview.
 * Consumes existing module application services without duplicating business logic or
 * accessing other modules' infrastructure repositories directly.
 */
@Service
public class DashboardService {

    private static final Logger log = LoggerFactory.getLogger(DashboardService.class);
    private static final int FOCUS_LIMIT = 12;
    private static final int SCHEDULE_LIMIT = 12;
    private static final int COMMITMENT_LIMIT = 8;
    private static final int INBOX_RECENT_LIMIT = 5;
    private static final int REMINDER_PREVIEW_LIMIT = 8;

    private final ProfileService profileService;
    private final SettingsService settingsService;
    private final TaskService taskService;
    private final CommitmentService commitmentService;
    private final CalendarService calendarService;
    private final InboxService inboxService;
    private final ReminderService reminderService;
    private final ReminderScheduler reminderScheduler;
    private final PersonalAdminService personalAdminService;
    private final Clock clock;

    public DashboardService(
            ProfileService profileService,
            SettingsService settingsService,
            TaskService taskService,
            CommitmentService commitmentService,
            CalendarService calendarService,
            InboxService inboxService,
            ReminderService reminderService,
            ReminderScheduler reminderScheduler,
            PersonalAdminService personalAdminService,
            Clock clock) {
        this.profileService = profileService;
        this.settingsService = settingsService;
        this.taskService = taskService;
        this.commitmentService = commitmentService;
        this.calendarService = calendarService;
        this.inboxService = inboxService;
        this.reminderService = reminderService;
        this.reminderScheduler = reminderScheduler;
        this.personalAdminService = personalAdminService;
        this.clock = clock;
    }

    public DashboardOverview getOverview(String requestedTimezone) {
        Instant now = clock.instant();
        ZoneId zone = resolveZone(requestedTimezone);
        ZonedDateTime zonedNow = now.atZone(zone);
        LocalDate today = zonedNow.toLocalDate();
        Instant startOfToday = today.atStartOfDay(zone).toInstant();
        Instant endOfToday = today.plusDays(1).atStartOfDay(zone).toInstant().minusNanos(1);
        Instant upcomingEnd = today.plusDays(7).atStartOfDay(zone).toInstant().minusNanos(1);

        List<String> degraded = new ArrayList<>();

        String displayName = "Local User";
        try {
            displayName = profileService.getOrCreateProfile().displayName();
        } catch (Exception ex) {
            log.warn("Dashboard profile section degraded: {}", ex.getMessage());
            degraded.add("profile");
        }

        // Tasks & Focus
        List<FocusItem> focusItems = new ArrayList<>();
        long tasksDueToday = 0;
        long activePending = 0;
        long overdueTasks = 0;
        try {
            var taskOverview = taskService.getOverview(zone.getId());
            tasksDueToday = taskOverview.today();
            activePending = taskService.countActivePendingTasks();
            overdueTasks = taskService.countOverdueActiveTasks();
            focusItems = buildFocusItems(endOfToday, now);
        } catch (Exception ex) {
            log.warn("Dashboard tasks section degraded: {}", ex.getMessage());
            degraded.add("tasks");
        }

        // Commitments
        List<UpcomingCommitmentItem> upcomingCommitments = List.of();
        long upcomingCommCount = 0;
        long overdueCommCount = 0;
        long commitmentsDueSoon = 0;
        try {
            var commOverview = commitmentService.getOverview();
            upcomingCommCount = commOverview.upcoming();
            overdueCommCount = commOverview.overdue();
            commitmentsDueSoon = commOverview.dueSoon();
            upcomingCommitments = buildUpcomingCommitments(today, zone);
        } catch (Exception ex) {
            log.warn("Dashboard commitments section degraded: {}", ex.getMessage());
            degraded.add("commitments");
        }

        // Upcoming Schedule (next 7 days via Calendar read model)
        List<SchedulePreviewItem> upcomingSchedule = List.of();
        try {
            upcomingSchedule = buildSchedulePreview(startOfToday, upcomingEnd, zone.getId(), SCHEDULE_LIMIT);
        } catch (Exception ex) {
            log.warn("Dashboard calendar section degraded: {}", ex.getMessage());
            degraded.add("calendar");
        }

        // Smart Inbox Snapshot
        InboxSnapshot inboxSnapshot = new InboxSnapshot(0, 0, 0, 0, List.of());
        try {
            inboxSnapshot = buildInboxSnapshot();
        } catch (Exception ex) {
            log.warn("Dashboard inbox section degraded: {}", ex.getMessage());
            degraded.add("inbox");
        }

        // Reminder Center Snapshot
        ReminderSnapshot reminderSnapshot = new ReminderSnapshot(0, 0, 0, 0, List.of());
        try {
            reminderSnapshot = buildReminderSnapshot();
        } catch (Exception ex) {
            log.warn("Dashboard reminders section degraded: {}", ex.getMessage());
            degraded.add("reminders");
        }

        // Personal Admin Snapshot (read-only delegation to PersonalAdminService)
        PersonalAdminSnapshot personalAdminSnapshot = new PersonalAdminSnapshot(0, 0, 0, 0, 0, 0, 0, List.of());
        try {
            var pa = personalAdminService.getOverview(zone.getId());
            List<PersonalAdminPreviewItem> paItems = pa.upcomingTimeline().stream()
                    .limit(6)
                    .map(t -> new PersonalAdminPreviewItem(
                            t.id(),
                            t.section(),
                            t.title(),
                            t.subtitle(),
                            t.targetDate() != null ? t.targetDate().toString() : null,
                            t.daysRemaining(),
                            t.statusLabel(),
                            t.amountMinor(),
                            t.currency(),
                            t.currency() != null ? com.dayflow.zero.personaladmin.domain.CurrencyRules.minorUnitDigits(t.currency()) : null))
                    .toList();
            personalAdminSnapshot = new PersonalAdminSnapshot(
                    pa.totalActiveObligations(),
                    pa.billsDueSoon(),
                    pa.upcomingSubscriptionRenewals(),
                    pa.insuranceRenewalsSoon(),
                    pa.expiringWarranties(),
                    pa.expiringDocuments(),
                    pa.overdueObligations(),
                    paItems);
        } catch (Exception ex) {
            log.warn("Dashboard personalAdmin section degraded: {}", ex.getMessage());
            degraded.add("personalAdmin");
        }

        // Productivity Metrics (7-day window ending today)
        ProductivityMetrics productivity = computeProductivity(
                today.minusDays(6), today, "7d", zone, activePending, overdueTasks, commitmentsDueSoon);

        DailySummary summary = new DailySummary(
                tasksDueToday,
                productivity.completedToday(),
                activePending,
                overdueTasks,
                upcomingCommCount,
                overdueCommCount,
                reminderSnapshot.dueCount()
        );

        return new DashboardOverview(
                greetingForHour(zonedNow.getHour()),
                displayName,
                zone.getId(),
                today.toString(),
                today.getDayOfWeek().getDisplayName(TextStyle.FULL, Locale.ENGLISH),
                summary,
                focusItems,
                upcomingSchedule,
                inboxSnapshot,
                upcomingCommitments,
                reminderSnapshot,
                productivity,
                personalAdminSnapshot,
                degraded
        );
    }

    @Transactional(readOnly = true)
    public ProductivityMetrics getProductivity(
            LocalDate fromDate,
            LocalDate toDate,
            String period,
            String requestedTimezone) {
        ZoneId zone = resolveZone(requestedTimezone);
        LocalDate today = clock.instant().atZone(zone).toLocalDate();

        String normalizedPeriod = (period == null || period.isBlank()) ? "7d" : period.trim().toLowerCase(Locale.ROOT);
        LocalDate end = toDate != null ? toDate : today;
        LocalDate start = fromDate;
        if (start == null) {
            int daysBack = switch (normalizedPeriod) {
                case "14d" -> 13;
                case "30d" -> 29;
                case "7d" -> 6;
                default -> throw new DomainValidationException(
                        "Invalid productivity period",
                        "Supported periods are 7d, 14d, and 30d.");
            };
            start = end.minusDays(daysBack);
        }
        if (end.isBefore(start)) {
            throw new DomainValidationException("Invalid date range", "'to' date must be on or after 'from' date.");
        }
        if (ChronoUnit.DAYS.between(start, end) > 90) {
            throw new DomainValidationException("Date range too wide", "Productivity queries cannot exceed 90 days.");
        }

        long pending = taskService.countActivePendingTasks();
        long overdue = taskService.countOverdueActiveTasks();
        long dueSoon = commitmentService.getOverview().dueSoon();
        return computeProductivity(start, end, normalizedPeriod, zone, pending, overdue, dueSoon);
    }

    @Transactional(readOnly = true)
    public TodayDashboardView getToday(String requestedTimezone) {
        Instant now = clock.instant();
        ZoneId zone = resolveZone(requestedTimezone);
        LocalDate today = now.atZone(zone).toLocalDate();
        Instant startOfToday = today.atStartOfDay(zone).toInstant();
        Instant endOfToday = today.plusDays(1).atStartOfDay(zone).toInstant().minusNanos(1);

        var taskOverview = taskService.getOverview(zone.getId());
        var commOverview = commitmentService.getOverview();
        ReminderDiagnostics diag = reminderScheduler.getDiagnostics();
        long completedToday = taskService.listCompletedInstantsInRange(startOfToday, endOfToday).size();

        DailySummary summary = new DailySummary(
                taskOverview.today(),
                completedToday,
                taskService.countActivePendingTasks(),
                taskService.countOverdueActiveTasks(),
                commOverview.upcoming(),
                commOverview.overdue(),
                diag.dueCount()
        );

        return new TodayDashboardView(
                today.toString(),
                zone.getId(),
                summary,
                buildFocusItems(endOfToday, now),
                buildSchedulePreview(startOfToday, endOfToday, zone.getId(), 25)
        );
    }

    @Transactional(readOnly = true)
    public UpcomingDashboardView getUpcoming(int days, String requestedTimezone) {
        int boundedDays = Math.min(Math.max(days, 1), 60);
        Instant now = clock.instant();
        ZoneId zone = resolveZone(requestedTimezone);
        LocalDate today = now.atZone(zone).toLocalDate();
        Instant from = today.atStartOfDay(zone).toInstant();
        Instant to = today.plusDays(boundedDays).atStartOfDay(zone).toInstant().minusNanos(1);

        return new UpcomingDashboardView(
                from,
                to,
                zone.getId(),
                buildSchedulePreview(from, to, zone.getId(), 40),
                buildUpcomingCommitments(today, zone)
        );
    }

    private List<FocusItem> buildFocusItems(Instant endOfToday, Instant now) {
        Map<String, String> catNames = new HashMap<>();
        for (Task.TaskCategory c : taskService.listCategories()) {
            catNames.put(c.id(), c.name());
        }

        List<FocusItem> items = new ArrayList<>();
        for (Task t : taskService.listFocusTasks(endOfToday, FOCUS_LIMIT)) {
            boolean overdue = t.dueAt() != null && t.dueAt().isBefore(now);
            items.add(new FocusItem(
                    t.id(),
                    "TASK",
                    t.title(),
                    t.priority().name(),
                    t.status().name(),
                    t.dueAt() != null ? t.dueAt() : t.startAt(),
                    overdue,
                    t.categoryId() != null ? catNames.getOrDefault(t.categoryId(), "Task") : "Task",
                    t.status() == TaskStatus.COMPLETED
            ));
        }

        // Include urgent/due-today commitments as distinct COMMITMENT focus items (never completed via task actions)
        Instant startOfLookback = now.minus(Duration.ofDays(30));
        for (Commitment c : commitmentService.listCommitmentsForCalendar(startOfLookback, endOfToday, false)) {
            if (items.size() >= FOCUS_LIMIT) break;
            if (c.status() == CommitmentStatus.UPCOMING) {
                boolean overdue = c.effectiveStatus() == CommitmentStatus.EffectiveStatus.OVERDUE;
                items.add(new FocusItem(
                        c.id(),
                        "COMMITMENT",
                        c.title(),
                        c.priority(),
                        c.effectiveStatus().name(),
                        c.dueAt() != null ? c.dueAt() : c.startsAt(),
                        overdue,
                        c.commitmentType().name().replace('_', ' '),
                        false
                ));
            }
        }
        return items;
    }

    private List<SchedulePreviewItem> buildSchedulePreview(Instant from, Instant to, String tz, int limit) {
        var cal = calendarService.getUnifiedCalendar(from, to, tz, Set.of(), null, false, null, limit);
        List<SchedulePreviewItem> list = new ArrayList<>(cal.entries().size());
        for (CalendarEntry e : cal.entries()) {
            list.add(new SchedulePreviewItem(
                    e.id(),
                    e.sourceType(),
                    e.sourceEntityId(),
                    e.category().name(),
                    e.title(),
                    e.startsAt(),
                    e.endsAt(),
                    e.allDay(),
                    e.dateOnly(),
                    e.completed(),
                    e.priority(),
                    e.location()
            ));
        }
        return list;
    }

    private InboxSnapshot buildInboxSnapshot() {
        InboxOverview ov = inboxService.getOverview();
        var recentPage = inboxService.listInbox(
                null, null, null, false,
                Pagination.PageRequest.of(0, INBOX_RECENT_LIMIT, "capturedAt", "desc"));
        List<InboxPreviewItem> recent = recentPage.items().stream()
                .map((InboxItem it) -> new InboxPreviewItem(
                        it.id(),
                        it.title(),
                        it.captureType().name(),
                        it.processingStatus().name(),
                        it.createdAt()))
                .toList();
        return new InboxSnapshot(
                ov.awaitingReview(),
                ov.processing(),
                ov.needsOcr(),
                ov.failed(),
                recent
        );
    }

    private List<UpcomingCommitmentItem> buildUpcomingCommitments(LocalDate today, ZoneId zone) {
        var page = commitmentService.list(
                "upcoming", null, null, null, null, null,
                Pagination.PageRequest.of(0, COMMITMENT_LIMIT, "dueAt", "asc"));
        List<UpcomingCommitmentItem> items = new ArrayList<>(page.items().size());
        for (Commitment c : page.items()) {
            Long daysRemaining = null;
            Instant anchor = c.dueAt() != null ? c.dueAt() : c.startsAt();
            if (anchor != null) {
                LocalDate targetDay = anchor.atZone(zone).toLocalDate();
                daysRemaining = ChronoUnit.DAYS.between(today, targetDay);
            }
            items.add(new UpcomingCommitmentItem(
                    c.id(),
                    c.title(),
                    c.commitmentType().name(),
                    c.status().name(),
                    c.effectiveStatus().name(),
                    c.priority(),
                    anchor,
                    daysRemaining,
                    c.amount(),
                    c.currency()
            ));
        }
        return items;
    }

    private ReminderSnapshot buildReminderSnapshot() {
        ReminderDiagnostics diag = reminderScheduler.getDiagnostics();
        List<Reminder> active = reminderService.list(null, null, null, false, REMINDER_PREVIEW_LIMIT);
        List<ReminderPreviewItem> preview = active.stream()
                .map(r -> new ReminderPreviewItem(
                        r.id(),
                        r.title(),
                        r.sourceType().name(),
                        r.sourceEntityId(),
                        r.status().name(),
                        r.effectiveStatus().name(),
                        r.scheduledAt(),
                        r.snoozedUntil()))
                .toList();
        return new ReminderSnapshot(
                diag.pendingCount(),
                diag.dueCount(),
                diag.failedCount(),
                diag.unreadNotificationCount(),
                preview
        );
    }

    private ProductivityMetrics computeProductivity(
            LocalDate fromDate,
            LocalDate toDate,
            String period,
            ZoneId zone,
            long pendingTasks,
            long overdueTasks,
            long commitmentsDueSoon) {
        Instant rangeStart = fromDate.atStartOfDay(zone).toInstant();
        Instant rangeEnd = toDate.plusDays(1).atStartOfDay(zone).toInstant().minusNanos(1);
        LocalDate today = clock.instant().atZone(zone).toLocalDate();

        List<Instant> completedInstants = taskService.listCompletedInstantsInRange(rangeStart, rangeEnd);
        Map<LocalDate, Long> countsByDay = new HashMap<>();
        long completedToday = 0;
        for (Instant inst : completedInstants) {
            LocalDate d = inst.atZone(zone).toLocalDate();
            countsByDay.merge(d, 1L, Long::sum);
            if (d.equals(today)) {
                completedToday++;
            }
        }

        List<DailyCompletionPoint> trend = new ArrayList<>();
        for (LocalDate cur = fromDate; !cur.isAfter(toDate); cur = cur.plusDays(1)) {
            trend.add(new DailyCompletionPoint(
                    cur.toString(),
                    cur.getDayOfWeek().getDisplayName(TextStyle.SHORT, Locale.ENGLISH),
                    countsByDay.getOrDefault(cur, 0L)
            ));
        }

        long completedInPeriod = completedInstants.size();
        long denominator = completedInPeriod + pendingTasks;
        double rate = denominator == 0
                ? 0.0
                : Math.round(((double) completedInPeriod / denominator) * 1000.0) / 10.0;

        return new ProductivityMetrics(
                period,
                fromDate.toString(),
                toDate.toString(),
                zone.getId(),
                completedToday,
                completedInPeriod,
                pendingTasks,
                overdueTasks,
                commitmentsDueSoon,
                rate,
                trend
        );
    }

    private ZoneId resolveZone(String requestedTimezone) {
        String candidate = requestedTimezone;
        if (candidate == null || candidate.isBlank()) {
            try {
                candidate = settingsService.getAllSettings().regional().timezone();
            } catch (Exception ignored) {
                candidate = "UTC";
            }
        }
        try {
            return ZoneId.of(candidate.trim());
        } catch (Exception e) {
            throw new DomainValidationException(
                    "Invalid timezone",
                    "Timezone '" + candidate + "' is not a valid IANA timezone identifier.");
        }
    }

    private static String greetingForHour(int hour) {
        if (hour < 12) return "Good morning";
        if (hour < 18) return "Good afternoon";
        return "Good evening";
    }
}
