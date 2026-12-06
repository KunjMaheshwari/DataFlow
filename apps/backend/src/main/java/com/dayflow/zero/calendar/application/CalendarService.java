package com.dayflow.zero.calendar.application;

import com.dayflow.zero.calendar.domain.CalendarEntry;
import com.dayflow.zero.calendar.domain.CalendarEvent;
import com.dayflow.zero.calendar.domain.CalendarEventCategory;
import com.dayflow.zero.calendar.infrastructure.CalendarEventRepository;
import com.dayflow.zero.commitments.application.CommitmentService;
import com.dayflow.zero.commitments.domain.Commitment;
import com.dayflow.zero.commitments.domain.CommitmentStatus;
import com.dayflow.zero.commitments.domain.CommitmentType;
import com.dayflow.zero.common.DomainValidationException;
import com.dayflow.zero.common.ResourceNotFoundException;
import com.dayflow.zero.common.TimeAndIdConfiguration;
import com.dayflow.zero.common.events.DomainEntityEvents;
import com.dayflow.zero.tasks.application.TaskService;
import com.dayflow.zero.tasks.domain.Task;
import com.dayflow.zero.tasks.domain.TaskStatus;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CalendarService {

    private static final Logger log = LoggerFactory.getLogger(CalendarService.class);
    private static final Duration MAX_QUERY_RANGE = Duration.ofDays(400);

    public record CreateEventCommand(
            String title,
            String description,
            Instant startsAt,
            Instant endsAt,
            boolean allDay,
            String timezone,
            String location,
            String category,
            String color
    ) {}

    public record UpdateEventCommand(
            String title,
            String description,
            Instant startsAt,
            Instant endsAt,
            Boolean allDay,
            String timezone,
            String location,
            String category,
            String color
    ) {}

    public record UnifiedCalendarResponse(
            Instant from,
            Instant to,
            String timezone,
            int totalEntries,
            List<CalendarEntry> entries
    ) {}

    private final CalendarEventRepository repository;
    private final TaskService taskService;
    private final CommitmentService commitmentService;
    private final Clock clock;
    private final ApplicationEventPublisher eventPublisher;

    @Autowired
    public CalendarService(
            CalendarEventRepository repository,
            TaskService taskService,
            CommitmentService commitmentService,
            Clock clock,
            ApplicationEventPublisher eventPublisher) {
        this.repository = repository;
        this.taskService = taskService;
        this.commitmentService = commitmentService;
        this.clock = clock;
        this.eventPublisher = eventPublisher;
    }

    public CalendarService(
            CalendarEventRepository repository,
            TaskService taskService,
            CommitmentService commitmentService,
            Clock clock) {
        this(repository, taskService, commitmentService, clock, event -> {});
    }

    @Transactional(readOnly = true)
    public UnifiedCalendarResponse getUnifiedCalendar(
            Instant from,
            Instant to,
            String timezone,
            Set<CalendarEventCategory> categories,
            String priorityFilter,
            boolean includeCompleted,
            String searchQuery,
            int limit) {
        if (from == null || to == null) {
            throw new DomainValidationException("Missing date range", "Query parameters 'from' and 'to' are required.");
        }
        if (to.isBefore(from)) {
            throw new DomainValidationException("Invalid date range", "'to' must be on or after 'from'.");
        }
        if (Duration.between(from, to).compareTo(MAX_QUERY_RANGE) > 0) {
            throw new DomainValidationException("Date range too wide", "Calendar queries cannot exceed 400 days.");
        }
        String validTz = CalendarEvent.validateTimezone(timezone);
        ZoneId zone = ZoneId.of(validTz);
        int boundedLimit = Math.min(Math.max(limit, 1), 1000);
        String normalizedSearch = searchQuery == null ? "" : searchQuery.trim().toLowerCase(Locale.ROOT);
        String normalizedPriority = priorityFilter == null || priorityFilter.isBlank()
                ? null : priorityFilter.trim().toUpperCase(Locale.ROOT);

        List<CalendarEntry> entries = new ArrayList<>();

        // 1. Independent Personal Calendar Events
        if (matchesCategory(categories, CalendarEventCategory.PERSONAL_EVENT)) {
            for (CalendarEvent ev : repository.findInRange(from, to, boundedLimit)) {
                entries.add(new CalendarEntry(
                        "event:" + ev.id(),
                        "CALENDAR_EVENT",
                        ev.id(),
                        CalendarEventCategory.PERSONAL_EVENT,
                        ev.title(),
                        ev.description(),
                        ev.startsAt(),
                        ev.endsAt(),
                        ev.allDay(),
                        false,
                        false,
                        "SCHEDULED",
                        null,
                        ev.location(),
                        ev.color(),
                        null,
                        null
                ));
            }
        }

        // 2. Tasks & Task Deadlines (deduplicated per day so a task doesn't accidentally appear twice)
        boolean wantTasks = matchesCategory(categories, CalendarEventCategory.TASK);
        boolean wantDeadlines = matchesCategory(categories, CalendarEventCategory.TASK_DEADLINE);
        if (wantTasks || wantDeadlines) {
            for (Task t : taskService.listTasksForCalendar(from, to, includeCompleted)) {
                boolean completed = t.status() == TaskStatus.COMPLETED;
                boolean hasStart = t.startAt() != null;
                boolean hasDue = t.dueAt() != null;

                if (hasStart && wantTasks && !t.startAt().isBefore(from) && !t.startAt().isAfter(to)) {
                    int durMin = t.estimatedDurationMinutes() != null ? t.estimatedDurationMinutes() : 60;
                    Instant end = t.startAt().plus(Duration.ofMinutes(durMin));
                    entries.add(new CalendarEntry(
                            "task:" + t.id(),
                            "TASK",
                            t.id(),
                            CalendarEventCategory.TASK,
                            t.title(),
                            t.description(),
                            t.startAt(),
                            end,
                            false,
                            false,
                            completed,
                            t.status().name(),
                            t.priority().name(),
                            "",
                            "",
                            null,
                            null
                    ));
                }

                // Emit TASK_DEADLINE only when the task has no startAt, or when dueAt falls on a distinct local day
                boolean distinctDeadline = hasDue && (!hasStart || !sameLocalDay(t.startAt(), t.dueAt(), zone));
                if (distinctDeadline && wantDeadlines && !t.dueAt().isBefore(from) && !t.dueAt().isAfter(to)) {
                    entries.add(new CalendarEntry(
                            "task-deadline:" + t.id(),
                            "TASK_DEADLINE",
                            t.id(),
                            CalendarEventCategory.TASK_DEADLINE,
                            t.title(),
                            t.description(),
                            t.dueAt(),
                            t.dueAt(),
                            false,
                            isMidnightUtcOrLocal(t.dueAt(), zone),
                            completed,
                            t.status().name(),
                            t.priority().name(),
                            "",
                            "",
                            null,
                            null
                    ));
                }
            }
        }

        // 3. Personal Commitments (mapped to APPOINTMENT, INTERVIEW, or COMMITMENT)
        for (Commitment c : commitmentService.listCommitmentsForCalendar(from, to, includeCompleted)) {
            CalendarEventCategory cat = mapCommitmentCategory(c.commitmentType());
            if (!matchesCategory(categories, cat)) {
                continue;
            }
            Instant start = c.startsAt() != null ? c.startsAt() : c.dueAt();
            Instant end = c.endsAt() != null ? c.endsAt() : start;
            if (start == null) continue;
            boolean completed = c.status() == CommitmentStatus.COMPLETED;
            boolean dateOnly = c.startsAt() == null && c.dueAt() != null && isMidnightUtcOrLocal(c.dueAt(), zone);
            entries.add(new CalendarEntry(
                    "commitment:" + c.id(),
                    "COMMITMENT",
                    c.id(),
                    cat,
                    c.title(),
                    c.description(),
                    start,
                    end,
                    false,
                    dateOnly,
                    completed,
                    c.effectiveStatus().name(),
                    c.priority(),
                    "",
                    "",
                    c.amount(),
                    c.currency()
            ));
        }

        // Apply priority & search filters, sort chronologically, bound size
        List<CalendarEntry> filtered = entries.stream()
                .filter(e -> normalizedPriority == null
                        || (e.priority() != null && e.priority().equalsIgnoreCase(normalizedPriority)))
                .filter(e -> normalizedSearch.isEmpty()
                        || e.title().toLowerCase(Locale.ROOT).contains(normalizedSearch)
                        || (e.description() != null && e.description().toLowerCase(Locale.ROOT).contains(normalizedSearch))
                        || (e.location() != null && e.location().toLowerCase(Locale.ROOT).contains(normalizedSearch)))
                .sorted(Comparator.comparing(CalendarEntry::startsAt)
                        .thenComparing(CalendarEntry::title, String.CASE_INSENSITIVE_ORDER))
                .limit(boundedLimit)
                .toList();

        return new UnifiedCalendarResponse(from, to, validTz, filtered.size(), filtered);
    }

    /* Independent Calendar Event CRUD */
    @Transactional
    public CalendarEvent createEvent(CreateEventCommand cmd) {
        String title = CalendarEvent.validateTitle(cmd.title());
        String description = CalendarEvent.validateDescription(cmd.description());
        String location = CalendarEvent.validateLocation(cmd.location());
        String tz = CalendarEvent.validateTimezone(cmd.timezone());
        CalendarEvent.validateRange(cmd.startsAt(), cmd.endsAt(), cmd.allDay());

        Instant now = clock.instant();
        String id = TimeAndIdConfiguration.newEntityId();
        CalendarEvent event = new CalendarEvent(
                id,
                title,
                description,
                cmd.startsAt(),
                cmd.endsAt(),
                cmd.allDay(),
                tz,
                location,
                cmd.category() != null ? cmd.category().trim() : "",
                cmd.color() != null ? cmd.color().trim() : "",
                now,
                now
        );
        repository.insert(event);
        publishCalendarSearchUpsert(event);
        log.info("Created independent calendar event (id={})", id);
        return event;
    }

    @Transactional(readOnly = true)
    public List<CalendarEvent> listEvents(Instant from, Instant to, int limit) {
        if (from != null && to != null) {
            if (to.isBefore(from)) {
                throw new DomainValidationException("Invalid date range", "'to' must be on or after 'from'.");
            }
            return repository.findInRange(from, to, limit);
        }
        return repository.findAll(limit);
    }

    @Transactional(readOnly = true)
    public List<CalendarEvent> listEventsPage(int limit, int offset) {
        return repository.findAllPage(limit, offset);
    }

    @Transactional(readOnly = true)
    public CalendarEvent getEvent(String id) {
        TimeAndIdConfiguration.requireValidId(id, "id");
        return repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Calendar event", id));
    }

    @Transactional
    public CalendarEvent updateEvent(String id, UpdateEventCommand cmd) {
        CalendarEvent cur = getEvent(id);
        String title = cmd.title() != null ? CalendarEvent.validateTitle(cmd.title()) : cur.title();
        String description = cmd.description() != null ? CalendarEvent.validateDescription(cmd.description()) : cur.description();
        Instant startsAt = cmd.startsAt() != null ? cmd.startsAt() : cur.startsAt();
        Instant endsAt = cmd.endsAt() != null ? cmd.endsAt() : cur.endsAt();
        boolean allDay = cmd.allDay() != null ? cmd.allDay() : cur.allDay();
        String tz = cmd.timezone() != null ? CalendarEvent.validateTimezone(cmd.timezone()) : cur.timezone();
        String location = cmd.location() != null ? CalendarEvent.validateLocation(cmd.location()) : cur.location();
        String category = cmd.category() != null ? cmd.category().trim() : cur.category();
        String color = cmd.color() != null ? cmd.color().trim() : cur.color();

        CalendarEvent.validateRange(startsAt, endsAt, allDay);
        CalendarEvent updated = new CalendarEvent(
                cur.id(), title, description, startsAt, endsAt, allDay, tz,
                location, category, color, cur.createdAt(), clock.instant()
        );
        repository.update(updated);
        publishCalendarSearchUpsert(updated);
        log.info("Updated calendar event (id={})", id);
        return updated;
    }

    @Transactional
    public void deleteEvent(String id) {
        getEvent(id);
        repository.deleteById(id);
        eventPublisher.publishEvent(new DomainEntityEvents.SourceEntityDeletedEvent("CALENDAR_EVENT", id));
        eventPublisher.publishEvent(new DomainEntityEvents.SearchIndexRemoveEvent("CALENDAR_EVENT", id));
        log.info("Deleted calendar event (id={})", id);
    }

    private void publishCalendarSearchUpsert(CalendarEvent e) {
        eventPublisher.publishEvent(new DomainEntityEvents.SearchIndexUpsertEvent(
                "CALENDAR_EVENT", e.id(), e.title(),
                (e.description() + " " + e.location()).trim(),
                e.category(), e.category(), "SCHEDULED",
                e.startsAt().toString().substring(0, 10), false, "calendar"));
    }

    private static boolean matchesCategory(Set<CalendarEventCategory> filter, CalendarEventCategory cat) {
        return filter == null || filter.isEmpty() || filter.contains(cat);
    }

    private static CalendarEventCategory mapCommitmentCategory(CommitmentType type) {
        if (type == CommitmentType.APPOINTMENT) return CalendarEventCategory.APPOINTMENT;
        if (type == CommitmentType.INTERVIEW) return CalendarEventCategory.INTERVIEW;
        return CalendarEventCategory.COMMITMENT;
    }

    private static boolean sameLocalDay(Instant a, Instant b, ZoneId zone) {
        LocalDate da = a.atZone(zone).toLocalDate();
        LocalDate db = b.atZone(zone).toLocalDate();
        return da.equals(db);
    }

    private static boolean isMidnightUtcOrLocal(Instant instant, ZoneId zone) {
        var zdt = instant.atZone(zone);
        return (zdt.getHour() == 0 && zdt.getMinute() == 0)
                || (instant.atZone(ZoneId.of("UTC")).getHour() == 0 && instant.atZone(ZoneId.of("UTC")).getMinute() == 0);
    }
}
