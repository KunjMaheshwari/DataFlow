package com.dayflow.zero.automation.domain;

import com.dayflow.zero.common.DomainValidationException;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Pure, framework-independent domain models and strict allowlist validation
 * for Local Workflow Automation (Phase 12 Component C).
 * No arbitrary scripts, shell commands, or SQL are permitted.
 */
public final class AutomationModels {

    public static final int MAX_CONDITIONS_PER_RULE = 10;
    public static final int MAX_ACTIONS_PER_RULE = 5;
    public static final int MAX_RULES_PER_TRIGGER_EVENT = 20;

    private AutomationModels() {}

    public enum TriggerType {
        TASK_CREATED,
        TASK_COMPLETED,
        TASK_OVERDUE,
        COMMITMENT_CREATED,
        COMMITMENT_APPROACHING_DEADLINE,
        COMMITMENT_OVERDUE,
        DOCUMENT_ADDED,
        INBOX_ITEM_READY_FOR_REVIEW,
        REMINDER_DELIVERED,
        DAILY_SCHEDULED;

        public static TriggerType parse(String raw) {
            if (raw == null || raw.isBlank()) {
                throw new DomainValidationException("Missing triggerType", "Field 'triggerType' is required.");
            }
            try {
                return TriggerType.valueOf(raw.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException e) {
                throw new DomainValidationException(
                        "Unsupported trigger type",
                        "Trigger '" + raw + "' is not supported.");
            }
        }
    }

    public enum ConditionField {
        TASK_PRIORITY,
        TASK_STATUS,
        COMMITMENT_TYPE,
        COMMITMENT_STATUS,
        DUE_DATE_WITHIN_DAYS,
        CATEGORY,
        TAGS,
        DOCUMENT_CATEGORY,
        INBOX_PROCESSING_STATUS;

        public static ConditionField parse(String raw) {
            if (raw == null || raw.isBlank()) {
                throw new DomainValidationException("Missing condition field", "Condition 'field' is required.");
            }
            try {
                return ConditionField.valueOf(raw.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException e) {
                throw new DomainValidationException(
                        "Unsupported condition field",
                        "Condition field '" + raw + "' is not in the allowlist.");
            }
        }
    }

    public enum ConditionOperator {
        EQUALS,
        NOT_EQUALS,
        CONTAINS,
        IN,
        LTE,
        GTE;

        public static ConditionOperator parse(String raw) {
            if (raw == null || raw.isBlank()) {
                throw new DomainValidationException("Missing condition operator", "Condition 'operator' is required.");
            }
            try {
                return ConditionOperator.valueOf(raw.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException e) {
                throw new DomainValidationException(
                        "Unsupported condition operator",
                        "Operator '" + raw + "' is not supported.");
            }
        }
    }

    public enum ActionType {
        CREATE_TASK(false),
        UPDATE_TASK(false),
        CHANGE_TASK_PRIORITY(false),
        ADD_TAG(false),
        CREATE_COMMITMENT(true),
        CREATE_REMINDER(false),
        ARCHIVE_INBOX_ITEM(true),
        CREATE_IN_APP_NOTIFICATION(false);

        private final boolean consequentialByDefault;

        ActionType(boolean consequentialByDefault) {
            this.consequentialByDefault = consequentialByDefault;
        }

        public boolean consequentialByDefault() {
            return consequentialByDefault;
        }

        public static ActionType parse(String raw) {
            if (raw == null || raw.isBlank()) {
                throw new DomainValidationException("Missing action type", "Action 'type' is required.");
            }
            try {
                return ActionType.valueOf(raw.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException e) {
                throw new DomainValidationException(
                        "Unsupported action type",
                        "Action '" + raw + "' is not in the safe deterministic allowlist.");
            }
        }
    }

    public enum ExecutionMode {
        AUTOMATIC,
        MANUAL_TEST,
        APPROVAL_CONFIRMED
    }

    public enum ExecutionStatus {
        SUCCEEDED,
        PENDING_APPROVAL,
        FAILED,
        SKIPPED,
        REJECTED
    }

    public record RuleCondition(
            ConditionField field,
            ConditionOperator operator,
            String value
    ) {
        public RuleCondition {
            if (field == null) {
                throw new DomainValidationException("Invalid condition", "Condition field is required.");
            }
            if (operator == null) {
                throw new DomainValidationException("Invalid condition", "Condition operator is required.");
            }
            value = value == null ? "" : value.trim();
            if (value.isEmpty() || value.length() > 200) {
                throw new DomainValidationException("Invalid condition value", "Condition value must be 1–200 characters.");
            }
        }
    }

    public record RuleAction(
            ActionType type,
            Map<String, String> params
    ) {
        public RuleAction {
            if (type == null) {
                throw new DomainValidationException("Invalid action", "Action type is required.");
            }
            params = params == null ? Map.of() : Map.copyOf(params);
            for (var e : params.entrySet()) {
                if (e.getKey() == null || e.getKey().length() > 64) {
                    throw new DomainValidationException("Invalid action parameter", "Action parameter key is invalid.");
                }
                if (e.getValue() != null && e.getValue().length() > 500) {
                    throw new DomainValidationException("Invalid action parameter", "Action parameter value exceeds 500 characters.");
                }
            }
        }
    }

    public record AutomationRule(
            String id,
            String name,
            String description,
            boolean enabled,
            TriggerType triggerType,
            List<RuleCondition> conditions,
            List<RuleAction> actions,
            boolean requiresApproval,
            long executionCount,
            Instant lastExecutedAt,
            String lastStatus,
            Instant createdAt,
            Instant updatedAt
    ) {}

    public record AutomationExecution(
            String id,
            String ruleId,
            String ruleName,
            TriggerType triggerType,
            String triggerEntityType,
            String triggerEntityId,
            String idempotencyKey,
            ExecutionMode mode,
            ExecutionStatus status,
            List<String> actionsSummary,
            String errorMessage,
            Instant startedAt,
            Instant completedAt
    ) {}

    public record AutomationMetadata(
            List<String> triggers,
            List<String> conditionFields,
            List<String> conditionOperators,
            List<String> actions
    ) {}

    public static String validateName(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new DomainValidationException("Missing rule name", "Rule name is required.");
        }
        String trimmed = raw.trim();
        if (trimmed.length() > 120) {
            throw new DomainValidationException("Rule name too long", "Rule name cannot exceed 120 characters.");
        }
        return trimmed;
    }

    public static String sanitizeDescription(String raw) {
        if (raw == null) return "";
        String trimmed = raw.trim();
        return trimmed.length() > 500 ? trimmed.substring(0, 500) : trimmed;
    }

    public static void validateRuleLists(List<RuleCondition> conditions, List<RuleAction> actions) {
        if (conditions != null && conditions.size() > MAX_CONDITIONS_PER_RULE) {
            throw new DomainValidationException(
                    "Too many conditions",
                    "A rule cannot have more than " + MAX_CONDITIONS_PER_RULE + " conditions.");
        }
        if (actions == null || actions.isEmpty()) {
            throw new DomainValidationException(
                    "Missing actions",
                    "An automation rule must define at least one safe action.");
        }
        if (actions.size() > MAX_ACTIONS_PER_RULE) {
            throw new DomainValidationException(
                    "Too many actions",
                    "A rule cannot have more than " + MAX_ACTIONS_PER_RULE + " actions.");
        }
    }
}
