package com.dayflow.zero.tasks.application;

import com.dayflow.zero.common.DomainConflictException;
import com.dayflow.zero.common.DomainValidationException;
import com.dayflow.zero.common.ResourceNotFoundException;
import com.dayflow.zero.common.TimeAndIdConfiguration;
import com.dayflow.zero.common.events.DomainEntityEvents;
import com.dayflow.zero.common.pagination.Pagination;
import com.dayflow.zero.inbox.application.InboxService;
import com.dayflow.zero.tasks.domain.RecurrenceFrequency;
import com.dayflow.zero.tasks.domain.Task;
import com.dayflow.zero.tasks.domain.Task.RecurringRule;
import com.dayflow.zero.tasks.domain.Task.TaskCategory;
import com.dayflow.zero.tasks.domain.Task.TaskDetails;
import com.dayflow.zero.tasks.domain.Task.TaskOverview;
import com.dayflow.zero.tasks.domain.Task.TaskTag;
import com.dayflow.zero.tasks.domain.TaskPriority;
import com.dayflow.zero.tasks.domain.TaskStatus;
import com.dayflow.zero.tasks.infrastructure.TaskRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TaskService {

    private static final Logger log = LoggerFactory.getLogger(TaskService.class);

    public record CreateTaskCommand(
            String title,
            String description,
            TaskPriority priority,
            Instant dueAt,
            Instant startAt,
            Integer estimatedDurationMinutes,
            String categoryId,
            String parentTaskId,
            String sourceInboxItemId,
            List<String> tagIds,
            RecurrenceInput recurrence
    ) {}

    public record UpdateTaskCommand(
            String title,
            String description,
            TaskStatus status,
            TaskPriority priority,
            boolean dueAtProvided,
            Instant dueAt,
            boolean startAtProvided,
            Instant startAt,
            Integer estimatedDurationMinutes,
            Integer actualDurationMinutes,
            boolean categoryIdProvided,
            String categoryId,
            Integer position,
            List<String> tagIds
    ) {}

    public record RecurrenceInput(
            RecurrenceFrequency frequency,
            int intervalValue,
            String timezone,
            Boolean active
    ) {}

    public record CompleteTaskResult(Task completedTask, Task nextOccurrence) {}

    private final TaskRepository repository;
    private final InboxService inboxService;
    private final Clock clock;
    private final ApplicationEventPublisher eventPublisher;

    @Autowired
    public TaskService(
            TaskRepository repository,
            InboxService inboxService,
            Clock clock,
            ApplicationEventPublisher eventPublisher) {
        this.repository = repository;
        this.inboxService = inboxService;
        this.clock = clock;
        this.eventPublisher = eventPublisher;
    }

    public TaskService(TaskRepository repository, InboxService inboxService, Clock clock) {
        this(repository, inboxService, clock, event -> {});
    }

    @Transactional
    public TaskDetails createTask(CreateTaskCommand cmd) {
        String title = Task.validateTitle(cmd.title());
        String description = Task.validateDescription(cmd.description());
        Task.validateDurations(cmd.estimatedDurationMinutes(), null);

        if (cmd.parentTaskId() != null) {
            validateParentHierarchy(null, cmd.parentTaskId());
        }
        if (cmd.categoryId() != null) {
            repository.findCategoryById(cmd.categoryId())
                    .orElseThrow(() -> new ResourceNotFoundException("Task category", cmd.categoryId()));
        }
        if (cmd.sourceInboxItemId() != null) {
            inboxService.getItem(cmd.sourceInboxItemId());
        }

        Instant now = clock.instant();
        String id = TimeAndIdConfiguration.newEntityId();
        Task task = new Task(
                id,
                title,
                description,
                TaskStatus.TODO,
                cmd.priority() != null ? cmd.priority() : TaskPriority.MEDIUM,
                cmd.dueAt(),
                cmd.startAt(),
                cmd.estimatedDurationMinutes(),
                null,
                cmd.categoryId(),
                cmd.parentTaskId(),
                cmd.sourceInboxItemId(),
                0,
                null,
                null,
                now,
                now
        );
        repository.insertTask(task);
        if (cmd.tagIds() != null && !cmd.tagIds().isEmpty()) {
            repository.replaceTaskTags(id, cmd.tagIds());
        }
        if (cmd.recurrence() != null) {
            saveRecurrenceRule(task, cmd.recurrence(), now);
        }
        log.info("Created task (id={})", id);
        if (task.dueAt() != null) {
            eventPublisher.publishEvent(new DomainEntityEvents.SourceEntityCreatedEvent(
                    "TASK_DEADLINE", id, task.title(), task.dueAt(), "TASK"));
        }
        TaskDetails createdDetails = getTaskDetails(id);
        publishTaskSearchUpsert(createdDetails);
        eventPublisher.publishEvent(new DomainEntityEvents.AutomationTriggerEvent(
                "TASK_CREATED", "TASK", task.id(),
                java.util.Map.of(
                        "title", task.title(),
                        "TASK_PRIORITY", task.priority().name(),
                        "TASK_STATUS", task.status().name()),
                "created"));
        return createdDetails;
    }

    @Transactional(readOnly = true)
    public List<Task> listTasksForCalendar(Instant from, Instant to, boolean includeCompleted) {
        return repository.findForCalendarRange(from, to, includeCompleted);
    }

    @Transactional(readOnly = true)
    public List<Task> listFocusTasks(Instant endOfToday, int limit) {
        return repository.findFocusTasks(endOfToday, limit);
    }

    @Transactional(readOnly = true)
    public List<Instant> listCompletedInstantsInRange(Instant from, Instant to) {
        return repository.findCompletedInstantsInRange(from, to);
    }

    @Transactional(readOnly = true)
    public long countActivePendingTasks() {
        return repository.countActivePending();
    }

    @Transactional(readOnly = true)
    public long countOverdueActiveTasks() {
        return repository.countOverdueActive(clock.instant());
    }

    @Transactional(readOnly = true)
    public TaskDetails getTaskDetails(String id) {
        Task task = requireTask(id);
        return new TaskDetails(
                task,
                repository.findTagsForTask(id),
                repository.getSubtaskProgress(id),
                repository.findSubtasks(id),
                repository.findPrerequisites(id),
                repository.findRecurrenceByTaskId(id).orElse(null)
        );
    }

    @Transactional(readOnly = true)
    public Pagination.PageResponse<Task> listTasks(
            String view,
            TaskStatus status,
            TaskPriority priority,
            String categoryId,
            String tagId,
            String query,
            String timezone,
            Pagination.PageRequest pageRequest) {
        ZoneId zone = parseZoneOrUtc(timezone);
        Instant now = clock.instant();
        LocalDate today = now.atZone(zone).toLocalDate();
        Instant todayStart = today.atStartOfDay(zone).toInstant();
        Instant todayEnd = today.plusDays(1).atStartOfDay(zone).toInstant();
        return repository.listTasks(view, status, priority, categoryId, tagId, query, now, todayStart, todayEnd, pageRequest);
    }

    @Transactional(readOnly = true)
    public TaskOverview getOverview(String timezone) {
        ZoneId zone = parseZoneOrUtc(timezone);
        Instant now = clock.instant();
        LocalDate today = now.atZone(zone).toLocalDate();
        return repository.getOverview(now, today.atStartOfDay(zone).toInstant(), today.plusDays(1).atStartOfDay(zone).toInstant());
    }

    @Transactional
    public TaskDetails updateTask(String id, UpdateTaskCommand cmd) {
        Task cur = requireTask(id);
        String nextTitle = cmd.title() != null ? Task.validateTitle(cmd.title()) : cur.title();
        String nextDesc = cmd.description() != null ? Task.validateDescription(cmd.description()) : cur.description();
        TaskStatus nextStatus = cmd.status() != null ? cmd.status() : cur.status();
        if (!cur.status().canTransitionTo(nextStatus)) {
            throw new DomainConflictException(
                    "Invalid task status transition",
                    "Cannot transition task from " + cur.status() + " to " + nextStatus + ".");
        }
        if (nextStatus == TaskStatus.IN_PROGRESS && repository.countIncompletePrerequisites(id) > 0) {
            throw new DomainConflictException(
                    "Task is blocked by prerequisites",
                    "Complete all prerequisite tasks before moving this task to IN_PROGRESS.");
        }

        TaskPriority nextPriority = cmd.priority() != null ? cmd.priority() : cur.priority();
        Instant nextDue = cmd.dueAtProvided() ? cmd.dueAt() : cur.dueAt();
        Instant nextStart = cmd.startAtProvided() ? cmd.startAt() : cur.startAt();
        Integer nextEst = cmd.estimatedDurationMinutes() != null ? cmd.estimatedDurationMinutes() : cur.estimatedDurationMinutes();
        Integer nextAct = cmd.actualDurationMinutes() != null ? cmd.actualDurationMinutes() : cur.actualDurationMinutes();
        Task.validateDurations(nextEst, nextAct);

        String nextCategory = cmd.categoryIdProvided() ? cmd.categoryId() : cur.categoryId();
        if (nextCategory != null) {
            repository.findCategoryById(nextCategory)
                    .orElseThrow(() -> new ResourceNotFoundException("Task category", nextCategory));
        }

        Instant now = clock.instant();
        // Preserve completion history even when reopened
        Instant nextCompletedAt = nextStatus == TaskStatus.COMPLETED ? now : cur.completedAt();

        Task updated = new Task(
                cur.id(), nextTitle, nextDesc, nextStatus, nextPriority,
                nextDue, nextStart, nextEst, nextAct, nextCategory,
                cur.parentTaskId(), cur.sourceInboxItemId(),
                cmd.position() != null ? cmd.position() : cur.position(),
                nextCompletedAt, cur.archivedAt(), cur.createdAt(), now
        );
        repository.updateTask(updated);
        if (cmd.tagIds() != null) {
            repository.replaceTaskTags(id, cmd.tagIds());
        }
        if (cur.status() != TaskStatus.COMPLETED && nextStatus == TaskStatus.COMPLETED) {
            recomputeDependentsAfterCompletion(id, now);
        }
        TaskDetails updatedDetails = getTaskDetails(id);
        publishTaskSearchUpsert(updatedDetails);
        return updatedDetails;
    }

    @Transactional
    public CompleteTaskResult completeTask(String id) {
        Task cur = requireTask(id);
        if (cur.status() == TaskStatus.COMPLETED) {
            return new CompleteTaskResult(cur, null);
        }
        if (repository.countIncompletePrerequisites(id) > 0) {
            throw new DomainConflictException(
                    "Task is blocked",
                    "Complete all prerequisite tasks before completing this task.");
        }
        Instant now = clock.instant();
        Task completed = new Task(
                cur.id(), cur.title(), cur.description(), TaskStatus.COMPLETED, cur.priority(),
                cur.dueAt(), cur.startAt(), cur.estimatedDurationMinutes(), cur.actualDurationMinutes(),
                cur.categoryId(), cur.parentTaskId(), cur.sourceInboxItemId(), cur.position(),
                now, cur.archivedAt(), cur.createdAt(), now
        );
        repository.updateTask(completed);
        recomputeDependentsAfterCompletion(id, now);

        // Recurring task: preserve completed record and generate next occurrence
        Task nextOccurrence = null;
        Optional<RecurringRule> ruleOpt = repository.findRecurrenceByTaskId(id);
        if (ruleOpt.isPresent() && ruleOpt.get().active()) {
            RecurringRule rule = ruleOpt.get();
            Instant base = cur.dueAt() != null ? cur.dueAt() : now;
            Instant nextDue = rule.frequency().nextOccurrence(base, rule.intervalValue(), rule.timezone());

            String nextId = TimeAndIdConfiguration.newEntityId();
            nextOccurrence = new Task(
                    nextId, cur.title(), cur.description(), TaskStatus.TODO, cur.priority(),
                    nextDue, null, cur.estimatedDurationMinutes(), null,
                    cur.categoryId(), cur.parentTaskId(), cur.sourceInboxItemId(), cur.position(),
                    null, null, now, now
            );
            repository.insertTask(nextOccurrence);
            List<String> tagIds = repository.findTagsForTask(id).stream().map(TaskTag::id).toList();
            if (!tagIds.isEmpty()) {
                repository.replaceTaskTags(nextId, tagIds);
            }
            // Deactivate rule on completed occurrence and move active recurrence rule to next occurrence
            repository.deactivateRecurrence(id, now);
            Instant followingDue = rule.frequency().nextOccurrence(nextDue, rule.intervalValue(), rule.timezone());
            repository.upsertRecurrence(new RecurringRule(
                    TimeAndIdConfiguration.newEntityId(), nextId, rule.frequency(),
                    rule.intervalValue(), rule.timezone(), followingDue, true, now, now));
        }

        publishTaskSearchUpsert(getTaskDetails(id));
        eventPublisher.publishEvent(new DomainEntityEvents.AutomationTriggerEvent(
                "TASK_COMPLETED", "TASK", id,
                java.util.Map.of(
                        "title", cur.title(),
                        "TASK_PRIORITY", cur.priority().name(),
                        "TASK_STATUS", "COMPLETED"),
                "completed-" + now.toEpochMilli()));
        if (nextOccurrence != null) {
            publishTaskSearchUpsert(getTaskDetails(nextOccurrence.id()));
        }
        return new CompleteTaskResult(completed, nextOccurrence);
    }

    @Transactional
    public TaskDetails reopenTask(String id) {
        Task cur = requireTask(id);
        if (!cur.status().canTransitionTo(TaskStatus.TODO)) {
            throw new DomainConflictException("Cannot reopen task", "Task in status " + cur.status() + " cannot be reopened.");
        }
        Instant now = clock.instant();
        TaskStatus targetStatus = repository.countIncompletePrerequisites(id) > 0 ? TaskStatus.BLOCKED : TaskStatus.TODO;
        // Explicitly preserve completedAt history when reopening
        Task reopened = new Task(
                cur.id(), cur.title(), cur.description(), targetStatus, cur.priority(),
                cur.dueAt(), cur.startAt(), cur.estimatedDurationMinutes(), cur.actualDurationMinutes(),
                cur.categoryId(), cur.parentTaskId(), cur.sourceInboxItemId(), cur.position(),
                cur.completedAt(), cur.archivedAt(), cur.createdAt(), now
        );
        repository.updateTask(reopened);
        // Reopening a prerequisite re-blocks its active dependent tasks
        for (String depId : repository.findDependentTaskIds(id)) {
            repository.findById(depId).ifPresent(dep -> {
                if (dep.status() == TaskStatus.TODO || dep.status() == TaskStatus.IN_PROGRESS) {
                    repository.updateTask(new Task(
                            dep.id(), dep.title(), dep.description(), TaskStatus.BLOCKED, dep.priority(),
                            dep.dueAt(), dep.startAt(), dep.estimatedDurationMinutes(), dep.actualDurationMinutes(),
                            dep.categoryId(), dep.parentTaskId(), dep.sourceInboxItemId(), dep.position(),
                            dep.completedAt(), dep.archivedAt(), dep.createdAt(), now));
                }
            });
        }
        TaskDetails reopenedDetails = getTaskDetails(id);
        publishTaskSearchUpsert(reopenedDetails);
        return reopenedDetails;
    }

    @Transactional
    public TaskDetails archiveTask(String id) {
        Task cur = requireTask(id);
        Instant now = clock.instant();
        repository.updateTask(new Task(
                cur.id(), cur.title(), cur.description(), cur.status(), cur.priority(),
                cur.dueAt(), cur.startAt(), cur.estimatedDurationMinutes(), cur.actualDurationMinutes(),
                cur.categoryId(), cur.parentTaskId(), cur.sourceInboxItemId(), cur.position(),
                cur.completedAt(), now, cur.createdAt(), now));
        TaskDetails archivedDetails = getTaskDetails(id);
        publishTaskSearchUpsert(archivedDetails);
        return archivedDetails;
    }

    @Transactional
    public TaskDetails restoreTask(String id) {
        Task cur = requireTask(id);
        Instant now = clock.instant();
        repository.updateTask(new Task(
                cur.id(), cur.title(), cur.description(), cur.status(), cur.priority(),
                cur.dueAt(), cur.startAt(), cur.estimatedDurationMinutes(), cur.actualDurationMinutes(),
                cur.categoryId(), cur.parentTaskId(), cur.sourceInboxItemId(), cur.position(),
                cur.completedAt(), null, cur.createdAt(), now));
        TaskDetails restoredDetails = getTaskDetails(id);
        publishTaskSearchUpsert(restoredDetails);
        return restoredDetails;
    }

    /**
     * Safe deletion policy: refuses to delete a parent task that still has subtasks
     * so subtasks are never silently destroyed.
     */
    @Transactional
    public void deleteTask(String id) {
        requireTask(id);
        long subtaskCount = repository.countAllSubtasks(id);
        if (subtaskCount > 0) {
            throw new DomainConflictException(
                    "Task has subtasks",
                    "Cannot delete a parent task while it still has " + subtaskCount + " subtask(s). Delete or reassign subtasks first.");
        }
        repository.deleteTaskById(id);
        eventPublisher.publishEvent(new DomainEntityEvents.SourceEntityDeletedEvent("TASK", id));
        eventPublisher.publishEvent(new DomainEntityEvents.SourceEntityDeletedEvent("TASK_DEADLINE", id));
        eventPublisher.publishEvent(new DomainEntityEvents.SearchIndexRemoveEvent("TASK", id));
    }

    private void publishTaskSearchUpsert(TaskDetails details) {
        Task t = details.task();
        String catName = t.categoryId() != null
                ? repository.findCategoryById(t.categoryId()).map(TaskCategory::name).orElse("")
                : "";
        String tagNames = details.tags().stream().map(TaskTag::name).reduce("", (a, b) -> (a + " " + b).trim());
        eventPublisher.publishEvent(new DomainEntityEvents.SearchIndexUpsertEvent(
                "TASK", t.id(), t.title(), t.description(),
                (catName + " " + tagNames + " " + t.priority().name()).trim(),
                catName, t.status().name(),
                t.dueAt() != null ? t.dueAt().toString().substring(0, 10) : null,
                t.archivedAt() != null, "tasks"));
    }

    /* Dependencies (DAG Cycle Detection + Auto Blocking/Unblocking) */
    @Transactional
    public TaskDetails addDependency(String taskId, String dependsOnTaskId) {
        if (taskId.equals(dependsOnTaskId)) {
            throw new DomainValidationException("Self-dependency rejected", "A task cannot depend on itself.");
        }
        Task task = requireTask(taskId);
        Task prereq = requireTask(dependsOnTaskId);

        // Cycle check: if taskId is reachable from dependsOnTaskId, adding taskId -> dependsOnTaskId creates a cycle
        if (isReachable(dependsOnTaskId, taskId)) {
            throw new DomainConflictException(
                    "Circular dependency detected",
                    "Adding this dependency would create a circular dependency graph.");
        }

        Instant now = clock.instant();
        repository.addDependency(taskId, dependsOnTaskId, now);

        if (prereq.status() != TaskStatus.COMPLETED
                && (task.status() == TaskStatus.TODO || task.status() == TaskStatus.IN_PROGRESS)) {
            repository.updateTask(new Task(
                    task.id(), task.title(), task.description(), TaskStatus.BLOCKED, task.priority(),
                    task.dueAt(), task.startAt(), task.estimatedDurationMinutes(), task.actualDurationMinutes(),
                    task.categoryId(), task.parentTaskId(), task.sourceInboxItemId(), task.position(),
                    task.completedAt(), task.archivedAt(), task.createdAt(), now));
        }
        return getTaskDetails(taskId);
    }

    @Transactional
    public TaskDetails removeDependency(String taskId, String dependsOnTaskId) {
        Task task = requireTask(taskId);
        repository.removeDependency(taskId, dependsOnTaskId);
        Instant now = clock.instant();
        if (task.status() == TaskStatus.BLOCKED && repository.countIncompletePrerequisites(taskId) == 0) {
            repository.updateTask(new Task(
                    task.id(), task.title(), task.description(), TaskStatus.TODO, task.priority(),
                    task.dueAt(), task.startAt(), task.estimatedDurationMinutes(), task.actualDurationMinutes(),
                    task.categoryId(), task.parentTaskId(), task.sourceInboxItemId(), task.position(),
                    task.completedAt(), task.archivedAt(), task.createdAt(), now));
        }
        return getTaskDetails(taskId);
    }

    /* Recurrence Management */
    @Transactional
    public TaskDetails setRecurrence(String taskId, RecurrenceInput input) {
        Task task = requireTask(taskId);
        saveRecurrenceRule(task, input, clock.instant());
        return getTaskDetails(taskId);
    }

    @Transactional
    public TaskDetails deleteRecurrence(String taskId) {
        requireTask(taskId);
        repository.deleteRecurrence(taskId);
        return getTaskDetails(taskId);
    }

    /* Categories & Tags */
    @Transactional(readOnly = true)
    public List<TaskCategory> listCategories() {
        return repository.listCategories();
    }

    @Transactional
    public TaskCategory createCategory(String name, String description) {
        String validName = Task.validateTitle(name);
        Instant now = clock.instant();
        TaskCategory cat = new TaskCategory(
                TimeAndIdConfiguration.newEntityId(),
                validName,
                description == null ? "" : description.trim(),
                now,
                now);
        repository.insertCategory(cat);
        return cat;
    }

    @Transactional
    public TaskCategory updateCategory(String id, String name, String description) {
        TaskCategory cur = repository.findCategoryById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Task category", id));
        TaskCategory updated = new TaskCategory(
                cur.id(),
                name != null ? Task.validateTitle(name) : cur.name(),
                description != null ? description.trim() : cur.description(),
                cur.createdAt(),
                clock.instant());
        repository.updateCategory(updated);
        return updated;
    }

    @Transactional
    public void deleteCategory(String id) {
        repository.findCategoryById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Task category", id));
        repository.deleteCategory(id);
    }

    @Transactional(readOnly = true)
    public List<TaskTag> listTags() {
        return repository.listTags();
    }

    @Transactional
    public TaskTag createTag(String name) {
        String validName = Task.validateTitle(name);
        Instant now = clock.instant();
        TaskTag tag = new TaskTag(TimeAndIdConfiguration.newEntityId(), validName, now, now);
        repository.insertTag(tag);
        return tag;
    }

    @Transactional
    public TaskTag renameTag(String id, String name) {
        TaskTag cur = repository.findTagById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Task tag", id));
        TaskTag updated = new TaskTag(cur.id(), Task.validateTitle(name), cur.createdAt(), clock.instant());
        repository.updateTag(updated);
        return updated;
    }

    @Transactional
    public void deleteTag(String id) {
        repository.findTagById(id).orElseThrow(() -> new ResourceNotFoundException("Task tag", id));
        repository.deleteTag(id);
    }

    /* Smart Inbox Explicit Conversion */
    @Transactional
    public TaskDetails convertInboxItemToTask(String inboxItemId, CreateTaskCommand cmd) {
        inboxService.getItem(inboxItemId);
        Optional<Task> existing = repository.findBySourceInboxItemId(inboxItemId);
        if (existing.isPresent()) {
            throw new DomainConflictException(
                    "Task already created from Inbox item",
                    "An active task ('" + existing.get().title() + "') was already created from this Inbox item.");
        }
        return createTask(new CreateTaskCommand(
                cmd.title(), cmd.description(), cmd.priority(), cmd.dueAt(), cmd.startAt(),
                cmd.estimatedDurationMinutes(), cmd.categoryId(), null, inboxItemId,
                cmd.tagIds(), cmd.recurrence()));
    }

    private void saveRecurrenceRule(Task task, RecurrenceInput input, Instant now) {
        String tz = (input.timezone() == null || input.timezone().isBlank()) ? "UTC" : input.timezone();
        Instant base = task.dueAt() != null ? task.dueAt() : now;
        Instant next = input.frequency().nextOccurrence(base, input.intervalValue(), tz);
        boolean active = input.active() == null || input.active();
        repository.upsertRecurrence(new RecurringRule(
                TimeAndIdConfiguration.newEntityId(), task.id(), input.frequency(),
                input.intervalValue(), tz, next, active, now, now));
    }

    private void recomputeDependentsAfterCompletion(String completedPrereqId, Instant now) {
        for (String depId : repository.findDependentTaskIds(completedPrereqId)) {
            repository.findById(depId).ifPresent(dep -> {
                if (dep.status() == TaskStatus.BLOCKED && repository.countIncompletePrerequisites(depId) == 0) {
                    repository.updateTask(new Task(
                            dep.id(), dep.title(), dep.description(), TaskStatus.TODO, dep.priority(),
                            dep.dueAt(), dep.startAt(), dep.estimatedDurationMinutes(), dep.actualDurationMinutes(),
                            dep.categoryId(), dep.parentTaskId(), dep.sourceInboxItemId(), dep.position(),
                            dep.completedAt(), dep.archivedAt(), dep.createdAt(), now));
                }
            });
        }
    }

    private boolean isReachable(String startNode, String targetNode) {
        Set<String> visited = new HashSet<>();
        Deque<String> queue = new ArrayDeque<>();
        queue.add(startNode);
        while (!queue.isEmpty()) {
            String cur = queue.poll();
            if (!visited.add(cur)) continue;
            for (String next : repository.findPrerequisiteIds(cur)) {
                if (next.equals(targetNode)) return true;
                if (!visited.contains(next)) queue.add(next);
            }
        }
        return false;
    }

    private void validateParentHierarchy(String childId, String parentId) {
        if (childId != null && childId.equals(parentId)) {
            throw new DomainConflictException("Circular hierarchy", "A task cannot be its own parent.");
        }
        int depth = 1;
        String current = parentId;
        Set<String> seen = new HashSet<>();
        while (current != null) {
            if (!seen.add(current) || (childId != null && current.equals(childId))) {
                throw new DomainConflictException("Circular hierarchy", "Circular parent-child task relationship detected.");
            }
            Task ancestor = requireTask(current);
            if (depth >= Task.MAX_HIERARCHY_DEPTH) {
                throw new DomainValidationException(
                        "Maximum subtask depth exceeded",
                        "Subtask nesting cannot exceed " + Task.MAX_HIERARCHY_DEPTH + " levels.");
            }
            current = ancestor.parentTaskId();
            depth++;
        }
    }

    private Task requireTask(String id) {
        TimeAndIdConfiguration.requireValidId(id, "id");
        return repository.findById(id).orElseThrow(() -> new ResourceNotFoundException("Task", id));
    }

    private static ZoneId parseZoneOrUtc(String tz) {
        if (tz == null || tz.isBlank()) return ZoneId.of("UTC");
        try {
            return ZoneId.of(tz);
        } catch (Exception e) {
            return ZoneId.of("UTC");
        }
    }
}
