package com.dayflow.zero.dashboard.application;

import com.dayflow.zero.common.DomainValidationException;
import com.dayflow.zero.dashboard.domain.AnalyticsModels.AnalyticsOverview;
import com.dayflow.zero.dashboard.domain.AnalyticsModels.CategoryCount;
import com.dayflow.zero.dashboard.domain.AnalyticsModels.DailyAnalytics;
import com.dayflow.zero.dashboard.domain.AnalyticsModels.MonthlyAnalytics;
import com.dayflow.zero.dashboard.domain.AnalyticsModels.ProductivityInsights;
import com.dayflow.zero.dashboard.domain.AnalyticsModels.TrendPoint;
import com.dayflow.zero.dashboard.domain.AnalyticsModels.WeeklyAnalytics;
import com.dayflow.zero.dashboard.domain.AnalyticsModels.WorkloadBucket;
import com.dayflow.zero.dashboard.infrastructure.AnalyticsRepository;
import com.dayflow.zero.system.application.SettingsService;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Deterministic Productivity Analytics service (Phase 12 Component B).
 * Respects user timezone & DST transitions; never uses AI to compute metrics.
 */
@Service
@Transactional(readOnly = true)
public class AnalyticsService {

    private final AnalyticsRepository repository;
    private final SettingsService settingsService;
    private final Clock clock;

    public AnalyticsService(
            AnalyticsRepository repository,
            SettingsService settingsService,
            Clock clock) {
        this.repository = repository;
        this.settingsService = settingsService;
        this.clock = clock;
    }

    public AnalyticsOverview getOverview(String requestedTimezone) {
        ZoneId zone = resolveZone(requestedTimezone);
        Instant now = clock.instant();
        LocalDate today = now.atZone(zone).toLocalDate();

        long totalTasks = repository.countTotalNonArchivedTasks();
        long completedTasks = repository.countCompletedNonArchivedTasks();
        long pendingTasks = repository.countPendingNonArchivedTasks();
        long overdueTasks = repository.countOverdueTasksAsOf(now);
        long activeCommitments = repository.countActiveCommitments();
        long upcomingObligations = repository.countUpcomingObligations(
                today.toString(), today.plusDays(30).toString());

        double pct = totalTasks == 0 ? 0.0 : round1((completedTasks * 100.0) / totalTasks);
        boolean hasData = totalTasks > 0 || activeCommitments > 0 || upcomingObligations > 0;

        return new AnalyticsOverview(
                zone.getId(), totalTasks, completedTasks, pendingTasks, overdueTasks,
                pct, activeCommitments, upcomingObligations, hasData);
    }

    public DailyAnalytics getDaily(String rawDate, String requestedTimezone) {
        ZoneId zone = resolveZone(requestedTimezone);
        Instant now = clock.instant();
        LocalDate day = parseDateOrToday(rawDate, now.atZone(zone).toLocalDate());

        // ZoneId.atStartOfDay handles DST 23h/25h transitions accurately
        Instant start = day.atStartOfDay(zone).toInstant();
        Instant end = day.plusDays(1).atStartOfDay(zone).toInstant().minusNanos(1);

        long completedToday = repository.countTasksCompletedInRange(start, end);
        long createdToday = repository.countTasksCreatedInRange(start, end);
        long overdueToday = repository.countTasksOverdueDueInRange(start, end, now);
        long commitmentsDueToday = repository.countCommitmentsDueInRange(start, end);

        long denom = completedToday + overdueToday + Math.max(0L, createdToday - completedToday);
        double rate = denom == 0 ? 0.0 : round1((completedToday * 100.0) / denom);
        boolean hasData = completedToday > 0 || createdToday > 0 || overdueToday > 0 || commitmentsDueToday > 0;

        return new DailyAnalytics(
                day.toString(), zone.getId(), completedToday, createdToday,
                overdueToday, commitmentsDueToday, rate, hasData);
    }

    public WeeklyAnalytics getWeekly(String rawEndDate, String requestedTimezone) {
        ZoneId zone = resolveZone(requestedTimezone);
        Instant now = clock.instant();
        LocalDate endDay = parseDateOrToday(rawEndDate, now.atZone(zone).toLocalDate());
        LocalDate startDay = endDay.minusDays(6);

        Instant rangeStart = startDay.atStartOfDay(zone).toInstant();
        Instant rangeEnd = endDay.plusDays(1).atStartOfDay(zone).toInstant().minusNanos(1);

        Map<LocalDate, Long> completedMap = bucketByLocalDate(repository.listTaskCompletedInstants(rangeStart, rangeEnd), zone);
        Map<LocalDate, Long> createdMap = bucketByLocalDate(repository.listTaskCreatedInstants(rangeStart, rangeEnd), zone);
        Map<LocalDate, Long> overdueMap = bucketByLocalDate(repository.listOverdueTaskDueInstants(rangeStart, rangeEnd, now), zone);
        Map<LocalDate, Long> commCompletedMap = bucketByLocalDate(repository.listCommitmentCompletedInstants(rangeStart, rangeEnd), zone);

        List<TrendPoint> points = new ArrayList<>(7);
        long totalCompleted = 0;
        long totalCreated = 0;
        long totalCommCompleted = 0;

        for (LocalDate cur = startDay; !cur.isAfter(endDay); cur = cur.plusDays(1)) {
            long comp = completedMap.getOrDefault(cur, 0L);
            long crea = createdMap.getOrDefault(cur, 0L);
            long ov = overdueMap.getOrDefault(cur, 0L);
            long cComp = commCompletedMap.getOrDefault(cur, 0L);
            totalCompleted += comp;
            totalCreated += crea;
            totalCommCompleted += cComp;
            points.add(new TrendPoint(
                    cur.toString(),
                    cur.getDayOfWeek().getDisplayName(TextStyle.SHORT, Locale.ENGLISH),
                    comp, crea, ov, cComp));
        }

        boolean hasData = totalCompleted > 0 || totalCreated > 0 || totalCommCompleted > 0
                || points.stream().anyMatch(p -> p.overdueTasks() > 0);

        return new WeeklyAnalytics(
                startDay.toString(), endDay.toString(), zone.getId(),
                totalCompleted, totalCreated, totalCommCompleted, points, hasData);
    }

    public MonthlyAnalytics getMonthly(String rawMonth, String requestedTimezone) {
        ZoneId zone = resolveZone(requestedTimezone);
        Instant now = clock.instant();
        YearMonth ym = parseYearMonthOrCurrent(rawMonth, YearMonth.from(now.atZone(zone).toLocalDate()));
        LocalDate startDay = ym.atDay(1);
        LocalDate endDay = ym.atEndOfMonth();

        Instant rangeStart = startDay.atStartOfDay(zone).toInstant();
        Instant rangeEnd = endDay.plusDays(1).atStartOfDay(zone).toInstant().minusNanos(1);

        YearMonth prevYm = ym.minusMonths(1);
        Instant prevStart = prevYm.atDay(1).atStartOfDay(zone).toInstant();
        Instant prevEnd = prevYm.atEndOfMonth().plusDays(1).atStartOfDay(zone).toInstant().minusNanos(1);

        List<Instant> compInstants = repository.listTaskCompletedInstants(rangeStart, rangeEnd);
        List<Instant> creaInstants = repository.listTaskCreatedInstants(rangeStart, rangeEnd);
        List<Instant> ovInstants = repository.listOverdueTaskDueInstants(rangeStart, rangeEnd, now);
        List<Instant> commInstants = repository.listCommitmentCompletedInstants(rangeStart, rangeEnd);

        long completed = compInstants.size();
        long created = creaInstants.size();
        long prevCompleted = repository.countTasksCompletedInRange(prevStart, prevEnd);
        long outstandingCommitments = repository.countActiveCommitments();

        double completionPct = (created == 0 && completed == 0)
                ? 0.0
                : round1((completed * 100.0) / Math.max(created, completed));
        double changePct = prevCompleted == 0
                ? (completed > 0 ? 100.0 : 0.0)
                : round1(((completed - prevCompleted) * 100.0) / prevCompleted);

        Map<LocalDate, Long> compMap = bucketByLocalDate(compInstants, zone);
        Map<LocalDate, Long> creaMap = bucketByLocalDate(creaInstants, zone);
        Map<LocalDate, Long> ovMap = bucketByLocalDate(ovInstants, zone);
        Map<LocalDate, Long> commMap = bucketByLocalDate(commInstants, zone);

        // Group into 4–5 weekly buckets for clean monthly trend visualization
        List<TrendPoint> weeklyBuckets = new ArrayList<>();
        LocalDate cursor = startDay;
        int weekNum = 1;
        while (!cursor.isAfter(endDay)) {
            LocalDate bucketEnd = cursor.plusDays(6).isAfter(endDay) ? endDay : cursor.plusDays(6);
            long wComp = 0, wCrea = 0, wOv = 0, wComm = 0;
            for (LocalDate d = cursor; !d.isAfter(bucketEnd); d = d.plusDays(1)) {
                wComp += compMap.getOrDefault(d, 0L);
                wCrea += creaMap.getOrDefault(d, 0L);
                wOv += ovMap.getOrDefault(d, 0L);
                wComm += commMap.getOrDefault(d, 0L);
            }
            weeklyBuckets.add(new TrendPoint(cursor.toString(), "W" + weekNum, wComp, wCrea, wOv, wComm));
            cursor = bucketEnd.plusDays(1);
            weekNum++;
        }

        boolean hasData = completed > 0 || created > 0 || outstandingCommitments > 0 || prevCompleted > 0;
        return new MonthlyAnalytics(
                ym.toString(), startDay.toString(), endDay.toString(), zone.getId(),
                completed, created, completionPct, outstandingCommitments,
                prevCompleted, changePct, weeklyBuckets, hasData);
    }

    public ProductivityInsights getInsights(String requestedTimezone) {
        ZoneId zone = resolveZone(requestedTimezone);
        Instant now = clock.instant();
        LocalDate today = now.atZone(zone).toLocalDate();
        Instant last30Start = today.minusDays(29).atStartOfDay(zone).toInstant();
        Instant last30End = today.plusDays(1).atStartOfDay(zone).toInstant().minusNanos(1);

        List<Instant> recentCompletions = repository.listTaskCompletedInstants(last30Start, last30End);
        List<CategoryCount> overdueCategories = repository.listFrequentlyOverdueCategories(now, 5);
        List<WorkloadBucket> workload = repository.listActiveWorkloadByPriority();
        Double rawAvgHours = repository.averageTaskCompletionHours();
        Double avgHours = rawAvgHours != null ? round1(rawAvgHours) : null;

        if (recentCompletions.isEmpty() && overdueCategories.isEmpty() && workload.isEmpty()) {
            return new ProductivityInsights(
                    zone.getId(), false, null, 0L, null, List.of(), List.of(),
                    "Not enough activity yet to compute deterministic productivity insights.",
                    "Complete a few tasks over several days to unlock weekday trends and completion-time insights.");
        }

        Map<DayOfWeek, Long> byDow = new EnumMap<>(DayOfWeek.class);
        for (Instant inst : recentCompletions) {
            DayOfWeek dow = inst.atZone(zone).getDayOfWeek();
            byDow.merge(dow, 1L, Long::sum);
        }

        String bestDay = null;
        long bestCount = 0L;
        for (var entry : byDow.entrySet()) {
            if (entry.getValue() > bestCount) {
                bestCount = entry.getValue();
                bestDay = entry.getKey().getDisplayName(TextStyle.FULL, Locale.ENGLISH);
            }
        }

        String summary = bestDay != null
                ? "Most tasks completed on " + bestDay + " (" + bestCount + " in the last 30 days)."
                : "Active workload tracked; complete tasks to identify your peak productivity day.";

        return new ProductivityInsights(
                zone.getId(),
                recentCompletions.size() >= 1,
                bestDay,
                bestCount,
                avgHours,
                overdueCategories,
                workload,
                summary,
                null);
    }

    private static Map<LocalDate, Long> bucketByLocalDate(List<Instant> instants, ZoneId zone) {
        Map<LocalDate, Long> map = new HashMap<>();
        for (Instant inst : instants) {
            map.merge(inst.atZone(zone).toLocalDate(), 1L, Long::sum);
        }
        return map;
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

    private static LocalDate parseDateOrToday(String raw, LocalDate fallback) {
        if (raw == null || raw.isBlank()) return fallback;
        try {
            return LocalDate.parse(raw.trim());
        } catch (DateTimeParseException e) {
            throw new DomainValidationException("Invalid date", "Date must use ISO format YYYY-MM-DD.");
        }
    }

    private static YearMonth parseYearMonthOrCurrent(String raw, YearMonth fallback) {
        if (raw == null || raw.isBlank()) return fallback;
        try {
            return YearMonth.parse(raw.trim());
        } catch (DateTimeParseException e) {
            throw new DomainValidationException("Invalid month", "Month must use ISO format YYYY-MM.");
        }
    }

    private static double round1(double val) {
        return Math.round(val * 10.0) / 10.0;
    }
}
