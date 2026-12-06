package com.dayflow.zero.automation.application;

import com.dayflow.zero.automation.domain.AutomationModels;
import com.dayflow.zero.automation.domain.AutomationModels.ActionType;
import com.dayflow.zero.automation.domain.AutomationModels.AutomationExecution;
import com.dayflow.zero.automation.domain.AutomationModels.AutomationRule;
import com.dayflow.zero.automation.domain.AutomationModels.ConditionField;
import com.dayflow.zero.automation.domain.AutomationModels.ConditionOperator;
import com.dayflow.zero.automation.domain.AutomationModels.ExecutionMode;
import com.dayflow.zero.automation.domain.AutomationModels.ExecutionStatus;
import com.dayflow.zero.automation.domain.AutomationModels.RuleAction;
import com.dayflow.zero.automation.domain.AutomationModels.RuleCondition;
import com.dayflow.zero.automation.domain.AutomationModels.TriggerType;
import com.dayflow.zero.automation.infrastructure.AutomationRepository;
import com.dayflow.zero.commitments.application.CommitmentService;
import com.dayflow.zero.commitments.domain.CommitmentType;
import com.dayflow.zero.common.DomainConflictException;
import com.dayflow.zero.common.TimeAndIdConfiguration;
import com.dayflow.zero.common.events.DomainEntityEvents.AutomationTriggerEvent;
import com.dayflow.zero.inbox.application.InboxService;
import com.dayflow.zero.reminders.application.ReminderService;
import com.dayflow.zero.reminders.domain.DeliveryChannel;
import com.dayflow.zero.reminders.domain.ReminderSourceType;
import com.dayflow.zero.reminders.domain.ScheduleKind;
import com.dayflow.zero.tasks.application.TaskService;
import com.dayflow.zero.tasks.domain.TaskPriority;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Deterministic, local-only workflow automation engine.
 * Guarantees:
 * - Zero recursive event loops via ThreadLocal ACTIVE_EXECUTION_ID guard.
 * - Zero duplicate executions via persisted automation_idempotency_keys.
 * - Explicit approval gating for consequential actions or rules marked requiresApproval=true.
 * - Strict allowlist execution (no scripts, shell commands, SQL, payments, or file deletion).
 */
@Component
public class AutomationEngine {

    private static final Logger log = LoggerFactory.getLogger(AutomationEngine.class);
    private static final ThreadLocal<String> ACTIVE_EXECUTION_ID = new ThreadLocal<>();

    private final AutomationRepository repository;
    private final TaskService taskService;
    private final CommitmentService commitmentService;
    private final ReminderService reminderService;
    private final InboxService inboxService;
    private final Clock clock;

    public AutomationEngine(
            AutomationRepository repository,
            TaskService taskService,
            CommitmentService commitmentService,
            ReminderService reminderService,
            InboxService inboxService,
            Clock clock) {
        this.repository = repository;
        this.taskService = taskService;
        this.commitmentService = commitmentService;
        this.reminderService = reminderService;
        this.inboxService = inboxService;
        this.clock = clock;
    }

    public boolean isInAutomationContext() {
        return ACTIVE_EXECUTION_ID.get() != null;
    }

    public List<AutomationExecution> handleEvent(AutomationTriggerEvent event) {
        if (event == null || event.triggerType() == null) {
            return List.of();
        }
        // Strict recursion guard: an action executed by an automation MUST NOT trigger another automation chain
        if (ACTIVE_EXECUTION_ID.get() != null) {
            log.debug("Suppressed recursive automation trigger {} (activeExecutionId={})",
                    event.triggerType(), ACTIVE_EXECUTION_ID.get());
            return List.of();
        }

        TriggerType triggerType;
        try {
            triggerType = TriggerType.parse(event.triggerType());
        } catch (Exception e) {
            return List.of();
        }

        List<AutomationRule> rules = repository.findEnabledByTrigger(
                triggerType, AutomationModels.MAX_RULES_PER_TRIGGER_EVENT);
        List<AutomationExecution> results = new ArrayList<>();
        Map<String, Object> attrs = event.attributes() != null ? event.attributes() : Map.of();

        for (AutomationRule rule : rules) {
            AutomationExecution exec = evaluateAndRunRule(
                    rule, triggerType, event.entityType(), event.entityId(), attrs,
                    event.idempotencySuffix(), ExecutionMode.AUTOMATIC, false);
            if (exec != null) {
                results.add(exec);
            }
        }
        return results;
    }

    public AutomationExecution runManualTest(
            AutomationRule rule,
            String entityType,
            String entityId,
            Map<String, Object> sampleAttributes,
            boolean dryRun) {
        return evaluateAndRunRule(
                rule,
                rule.triggerType(),
                entityType != null ? entityType : "MANUAL",
                entityId != null ? entityId : "",
                sampleAttributes != null ? sampleAttributes : Map.of(),
                "manual-" + TimeAndIdConfiguration.newEntityId(),
                ExecutionMode.MANUAL_TEST,
                dryRun);
    }

    public AutomationExecution executeApproved(AutomationRule rule, AutomationExecution pending, Map<String, Object> attrs) {
        Instant now = clock.instant();
        List<String> summaries = new ArrayList<>();
        ACTIVE_EXECUTION_ID.set(pending.id());
        try {
            for (RuleAction action : rule.actions()) {
                summaries.add(executeAction(action, pending.triggerEntityId(), attrs));
            }
            repository.updateExecutionStatus(
                    pending.id(), ExecutionMode.APPROVAL_CONFIRMED, ExecutionStatus.SUCCEEDED,
                    summaries, null, clock.instant());
            repository.recordRuleRunStats(rule.id(), clock.instant(), ExecutionStatus.SUCCEEDED);
            return repository.findExecutionById(pending.id()).orElseThrow();
        } catch (Exception ex) {
            String err = safeError(ex);
            repository.updateExecutionStatus(
                    pending.id(), ExecutionMode.APPROVAL_CONFIRMED, ExecutionStatus.FAILED,
                    summaries, err, clock.instant());
            repository.recordRuleRunStats(rule.id(), clock.instant(), ExecutionStatus.FAILED);
            log.warn("Approved automation execution {} failed: {}", pending.id(), err);
            return repository.findExecutionById(pending.id()).orElseThrow();
        } finally {
            ACTIVE_EXECUTION_ID.remove();
        }
    }

    private AutomationExecution evaluateAndRunRule(
            AutomationRule rule,
            TriggerType triggerType,
            String entityType,
            String entityId,
            Map<String, Object> attrs,
            String idempotencySuffix,
            ExecutionMode mode,
            boolean dryRun) {
        Instant startedAt = clock.instant();
        String execId = TimeAndIdConfiguration.newEntityId();
        String safeEntityType = entityType != null ? entityType : "";
        String safeEntityId = entityId != null ? entityId : "";

        // 1. Evaluate deterministic allowlisted conditions
        if (!matchesAllConditions(rule.conditions(), attrs)) {
            if (mode == ExecutionMode.MANUAL_TEST) {
                AutomationExecution skipped = new AutomationExecution(
                        execId, rule.id(), rule.name(), triggerType, safeEntityType, safeEntityId,
                        null, mode, ExecutionStatus.SKIPPED,
                        List.of("Conditions did not match sample payload."), null, startedAt, clock.instant());
                repository.insertExecution(skipped, attrs);
                return skipped;
            }
            return null;
        }

        // 2. Idempotency / duplicate prevention for automatic runs
        String idemKey = null;
        if (mode == ExecutionMode.AUTOMATIC) {
            String suffix = (idempotencySuffix != null && !idempotencySuffix.isBlank()) ? idempotencySuffix : "v1";
            idemKey = rule.id() + ":" + triggerType.name() + ":" + safeEntityId + ":" + suffix;
            if (!repository.tryClaimIdempotencyKey(idemKey, rule.id(), execId, startedAt)) {
                log.debug("Skipped duplicate automation execution (idemKey={})", idemKey);
                return null;
            }
        }

        // 3. Dry-run manual test preview
        if (dryRun) {
            List<String> preview = rule.actions().stream()
                    .map(a -> "[DRY-RUN] Would execute " + a.type().name() + " " + a.params())
                    .toList();
            AutomationExecution exec = new AutomationExecution(
                    execId, rule.id(), rule.name(), triggerType, safeEntityType, safeEntityId,
                    idemKey, mode, ExecutionStatus.SUCCEEDED, preview, null, startedAt, clock.instant());
            repository.insertExecution(exec, attrs);
            return exec;
        }

        // 4. Approval gate for consequential actions or rules requiring explicit approval
        boolean needsApproval = mode == ExecutionMode.AUTOMATIC
                && (rule.requiresApproval()
                    || rule.actions().stream().anyMatch(a -> a.type().consequentialByDefault()));
        if (needsApproval) {
            List<String> planned = rule.actions().stream()
                    .map(a -> "Awaiting approval: " + a.type().name())
                    .toList();
            AutomationExecution pending = new AutomationExecution(
                    execId, rule.id(), rule.name(), triggerType, safeEntityType, safeEntityId,
                    idemKey, mode, ExecutionStatus.PENDING_APPROVAL, planned, null, startedAt, null);
            repository.insertExecution(pending, attrs);
            repository.recordRuleRunStats(rule.id(), startedAt, ExecutionStatus.PENDING_APPROVAL);
            return pending;
        }

        // 5. Execute safe deterministic actions under recursion guard
        List<String> summaries = new ArrayList<>();
        ACTIVE_EXECUTION_ID.set(execId);
        try {
            for (RuleAction action : rule.actions()) {
                summaries.add(executeAction(action, safeEntityId, attrs));
            }
            Instant completedAt = clock.instant();
            AutomationExecution succeeded = new AutomationExecution(
                    execId, rule.id(), rule.name(), triggerType, safeEntityType, safeEntityId,
                    idemKey, mode, ExecutionStatus.SUCCEEDED, summaries, null, startedAt, completedAt);
            repository.insertExecution(succeeded, attrs);
            repository.recordRuleRunStats(rule.id(), completedAt, ExecutionStatus.SUCCEEDED);
            return succeeded;
        } catch (Exception ex) {
            Instant completedAt = clock.instant();
            String err = safeError(ex);
            AutomationExecution failed = new AutomationExecution(
                    execId, rule.id(), rule.name(), triggerType, safeEntityType, safeEntityId,
                    idemKey, mode, ExecutionStatus.FAILED, summaries, err, startedAt, completedAt);
            repository.insertExecution(failed, attrs);
            repository.recordRuleRunStats(rule.id(), completedAt, ExecutionStatus.FAILED);
            log.warn("Automation rule {} ({}) failed safely: {}", rule.id(), rule.name(), err);
            return failed;
        } finally {
            ACTIVE_EXECUTION_ID.remove();
        }
    }

    private String executeAction(RuleAction action, String triggerEntityId, Map<String, Object> attrs) {
        Map<String, String> p = action.params();
        return switch (action.type()) {
            case CREATE_TASK -> {
                String title = interpolate(p.getOrDefault("title", "Automated follow-up task"), attrs);
                String desc = interpolate(p.getOrDefault("description", "Created by local DayFlow Zero automation."), attrs);
                TaskPriority prio = parsePriority(p.getOrDefault("priority", "MEDIUM"));
                var created = taskService.createTask(new TaskService.CreateTaskCommand(
                        title, desc, prio, null, null, null, null, null, null, null, null));
                yield "Created task '" + created.task().title() + "' (" + created.task().id() + ")";
            }
            case UPDATE_TASK -> {
                String targetId = p.getOrDefault("taskId", triggerEntityId);
                String title = p.containsKey("title") ? interpolate(p.get("title"), attrs) : null;
                String desc = p.containsKey("description") ? interpolate(p.get("description"), attrs) : null;
                var updated = taskService.updateTask(targetId, new TaskService.UpdateTaskCommand(
                        title, desc, null, null, false, null, false, null,
                        null, null, false, null, null, null));
                yield "Updated task '" + updated.task().title() + "'";
            }
            case CHANGE_TASK_PRIORITY -> {
                String targetId = p.getOrDefault("taskId", triggerEntityId);
                TaskPriority prio = parsePriority(p.getOrDefault("priority", "HIGH"));
                var updated = taskService.updateTask(targetId, new TaskService.UpdateTaskCommand(
                        null, null, null, prio, false, null, false, null,
                        null, null, false, null, null, null));
                yield "Changed priority of '" + updated.task().title() + "' to " + prio.name();
            }
            case ADD_TAG -> {
                String targetId = p.getOrDefault("taskId", triggerEntityId);
                String tagName = p.getOrDefault("tag", "automated").trim();
                String tagId = taskService.listTags().stream()
                        .filter(t -> t.name().equalsIgnoreCase(tagName))
                        .map(t -> t.id())
                        .findFirst()
                        .orElseGet(() -> taskService.createTag(tagName).id());
                var details = taskService.getTaskDetails(targetId);
                List<String> tagIds = new ArrayList<>(details.tags().stream().map(t -> t.id()).toList());
                if (!tagIds.contains(tagId)) {
                    tagIds.add(tagId);
                    taskService.updateTask(targetId, new TaskService.UpdateTaskCommand(
                            null, null, null, null, false, null, false, null,
                            null, null, false, null, null, tagIds));
                }
                yield "Added tag '" + tagName + "' to task " + targetId;
            }
            case CREATE_COMMITMENT -> {
                String title = interpolate(p.getOrDefault("title", "Automated commitment"), attrs);
                CommitmentType type = CommitmentType.parse(p.getOrDefault("commitmentType", "OTHER"));
                int daysAhead = parseIntOr(p.get("dueInDays"), 3);
                Instant dueAt = clock.instant().plus(Duration.ofDays(Math.max(0, Math.min(daysAhead, 365))));
                var created = commitmentService.create(new CommitmentService.CreateCommitmentCommand(
                        title, "Created by local automation", type, "MEDIUM",
                        null, null, dueAt, null, null, null, null, "", false, null));
                yield "Created commitment '" + created.title() + "'";
            }
            case CREATE_REMINDER -> {
                String title = interpolate(p.getOrDefault("title", "Automation reminder"), attrs);
                String msg = interpolate(p.getOrDefault("message", "Scheduled by local workflow automation"), attrs);
                int minsAhead = parseIntOr(p.get("inMinutes"), 60);
                Instant scheduledAt = clock.instant().plus(Duration.ofMinutes(Math.max(1, Math.min(minsAhead, 43200))));
                try {
                    var rem = reminderService.create(new ReminderService.CreateReminderCommand(
                            title, msg, ReminderSourceType.CUSTOM, null,
                            scheduledAt, "UTC", ScheduleKind.FIXED_INSTANT, DeliveryChannel.IN_APP, null, 1));
                    yield "Scheduled reminder '" + rem.title() + "'";
                } catch (DomainConflictException dup) {
                    yield "Skipped duplicate reminder '" + title + "'";
                }
            }
            case ARCHIVE_INBOX_ITEM -> {
                String targetId = p.getOrDefault("inboxItemId", triggerEntityId);
                var archived = inboxService.archiveItem(targetId);
                yield "Archived inbox item '" + archived.title() + "'";
            }
            case CREATE_IN_APP_NOTIFICATION -> {
                String title = interpolate(p.getOrDefault("title", "Automation Notice"), attrs);
                String msg = interpolate(p.getOrDefault("message", "Workflow rule executed locally."), attrs);
                // Reuses existing Reminder Engine with 1-minute IN_APP delivery (no duplicate notification stack)
                Instant soon = clock.instant().plus(Duration.ofSeconds(15));
                try {
                    reminderService.create(new ReminderService.CreateReminderCommand(
                            title, msg, ReminderSourceType.CUSTOM, null,
                            soon, "UTC", ScheduleKind.FIXED_INSTANT, DeliveryChannel.IN_APP, null, 1));
                } catch (DomainConflictException ignored) {
                    // Already scheduled
                }
                yield "Queued in-app notification '" + title + "'";
            }
        };
    }

    public static boolean matchesAllConditions(List<RuleCondition> conditions, Map<String, Object> attrs) {
        if (conditions == null || conditions.isEmpty()) {
            return true;
        }
        for (RuleCondition c : conditions) {
            if (!matchesCondition(c, attrs)) {
                return false;
            }
        }
        return true;
    }

    private static boolean matchesCondition(RuleCondition c, Map<String, Object> attrs) {
        Object rawActual = attrs.get(c.field().name());
        if (rawActual == null) {
            rawActual = attrs.get(c.field().name().toLowerCase(Locale.ROOT));
        }
        if (rawActual == null) {
            return c.operator() == ConditionOperator.NOT_EQUALS;
        }
        String actual = Objects.toString(rawActual, "").trim();
        String expected = c.value().trim();

        return switch (c.operator()) {
            case EQUALS -> actual.equalsIgnoreCase(expected);
            case NOT_EQUALS -> !actual.equalsIgnoreCase(expected);
            case CONTAINS -> actual.toLowerCase(Locale.ROOT).contains(expected.toLowerCase(Locale.ROOT));
            case IN -> {
                for (String part : expected.split(",")) {
                    if (actual.equalsIgnoreCase(part.trim())) yield true;
                }
                yield false;
            }
            case LTE -> compareNumeric(actual, expected) <= 0;
            case GTE -> compareNumeric(actual, expected) >= 0;
        };
    }

    private static int compareNumeric(String a, String b) {
        try {
            return Double.compare(Double.parseDouble(a), Double.parseDouble(b));
        } catch (NumberFormatException e) {
            return a.compareToIgnoreCase(b);
        }
    }

    private static String interpolate(String template, Map<String, Object> attrs) {
        if (template == null) return "";
        String title = Objects.toString(attrs.getOrDefault("title", ""), "");
        return template.replace("{{title}}", title).trim();
    }

    private static TaskPriority parsePriority(String raw) {
        try {
            return TaskPriority.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (Exception e) {
            return TaskPriority.MEDIUM;
        }
    }

    private static int parseIntOr(String raw, int fallback) {
        if (raw == null || raw.isBlank()) return fallback;
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static String safeError(Exception ex) {
        String msg = ex.getMessage();
        if (msg == null || msg.isBlank()) return ex.getClass().getSimpleName();
        return msg.length() > 300 ? msg.substring(0, 300) : msg;
    }
}
