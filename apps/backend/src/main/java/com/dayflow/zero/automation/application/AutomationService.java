package com.dayflow.zero.automation.application;

import com.dayflow.zero.automation.domain.AutomationModels;
import com.dayflow.zero.automation.domain.AutomationModels.ActionType;
import com.dayflow.zero.automation.domain.AutomationModels.AutomationExecution;
import com.dayflow.zero.automation.domain.AutomationModels.AutomationMetadata;
import com.dayflow.zero.automation.domain.AutomationModels.AutomationRule;
import com.dayflow.zero.automation.domain.AutomationModels.ConditionField;
import com.dayflow.zero.automation.domain.AutomationModels.ConditionOperator;
import com.dayflow.zero.automation.domain.AutomationModels.ExecutionMode;
import com.dayflow.zero.automation.domain.AutomationModels.ExecutionStatus;
import com.dayflow.zero.automation.domain.AutomationModels.RuleAction;
import com.dayflow.zero.automation.domain.AutomationModels.RuleCondition;
import com.dayflow.zero.automation.domain.AutomationModels.TriggerType;
import com.dayflow.zero.automation.infrastructure.AutomationRepository;
import com.dayflow.zero.common.DomainConflictException;
import com.dayflow.zero.common.ResourceNotFoundException;
import com.dayflow.zero.common.TimeAndIdConfiguration;
import com.dayflow.zero.common.pagination.Pagination;
import java.time.Clock;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AutomationService {

    public record ConditionInput(String field, String operator, String value) {}

    public record ActionInput(String type, Map<String, String> params) {}

    public record SaveRuleCommand(
            String name,
            String description,
            Boolean enabled,
            String triggerType,
            List<ConditionInput> conditions,
            List<ActionInput> actions,
            Boolean requiresApproval
    ) {}

    private final AutomationRepository repository;
    private final AutomationEngine engine;
    private final Clock clock;

    public AutomationService(AutomationRepository repository, AutomationEngine engine, Clock clock) {
        this.repository = repository;
        this.engine = engine;
        this.clock = clock;
    }

    public AutomationMetadata getMetadata() {
        return new AutomationMetadata(
                Arrays.stream(TriggerType.values()).map(Enum::name).toList(),
                Arrays.stream(ConditionField.values()).map(Enum::name).toList(),
                Arrays.stream(ConditionOperator.values()).map(Enum::name).toList(),
                Arrays.stream(ActionType.values()).map(Enum::name).toList());
    }

    @Transactional(readOnly = true)
    public List<AutomationRule> listRules() {
        return repository.listAllRules();
    }

    @Transactional(readOnly = true)
    public AutomationRule getRule(String id) {
        TimeAndIdConfiguration.requireValidId(id, "id");
        return repository.findRuleById(id)
                .orElseThrow(() -> new ResourceNotFoundException("AutomationRule", id));
    }

    @Transactional
    public AutomationRule createRule(SaveRuleCommand cmd) {
        String name = AutomationModels.validateName(cmd.name());
        String description = AutomationModels.sanitizeDescription(cmd.description());
        TriggerType trigger = TriggerType.parse(cmd.triggerType());
        List<RuleCondition> conditions = parseConditions(cmd.conditions());
        List<RuleAction> actions = parseActions(cmd.actions());
        AutomationModels.validateRuleLists(conditions, actions);

        Instant now = clock.instant();
        AutomationRule rule = new AutomationRule(
                TimeAndIdConfiguration.newEntityId(),
                name, description,
                cmd.enabled() == null || cmd.enabled(),
                trigger, conditions, actions,
                cmd.requiresApproval() != null && cmd.requiresApproval(),
                0L, null, null, now, now);
        repository.insertRule(rule);
        return rule;
    }

    @Transactional
    public AutomationRule updateRule(String id, SaveRuleCommand cmd) {
        AutomationRule cur = getRule(id);
        String name = cmd.name() != null ? AutomationModels.validateName(cmd.name()) : cur.name();
        String description = cmd.description() != null ? AutomationModels.sanitizeDescription(cmd.description()) : cur.description();
        boolean enabled = cmd.enabled() != null ? cmd.enabled() : cur.enabled();
        TriggerType trigger = cmd.triggerType() != null ? TriggerType.parse(cmd.triggerType()) : cur.triggerType();
        List<RuleCondition> conditions = cmd.conditions() != null ? parseConditions(cmd.conditions()) : cur.conditions();
        List<RuleAction> actions = cmd.actions() != null ? parseActions(cmd.actions()) : cur.actions();
        boolean requiresApproval = cmd.requiresApproval() != null ? cmd.requiresApproval() : cur.requiresApproval();
        AutomationModels.validateRuleLists(conditions, actions);

        AutomationRule updated = new AutomationRule(
                cur.id(), name, description, enabled, trigger, conditions, actions, requiresApproval,
                cur.executionCount(), cur.lastExecutedAt(), cur.lastStatus(), cur.createdAt(), clock.instant());
        repository.updateRule(updated);
        return updated;
    }

    @Transactional
    public AutomationRule toggleRule(String id, boolean enabled) {
        AutomationRule cur = getRule(id);
        AutomationRule updated = new AutomationRule(
                cur.id(), cur.name(), cur.description(), enabled, cur.triggerType(),
                cur.conditions(), cur.actions(), cur.requiresApproval(),
                cur.executionCount(), cur.lastExecutedAt(), cur.lastStatus(), cur.createdAt(), clock.instant());
        repository.updateRule(updated);
        return updated;
    }

    @Transactional
    public void deleteRule(String id) {
        getRule(id);
        repository.deleteRule(id);
    }

    public AutomationExecution testRule(
            String id, String entityType, String entityId, Map<String, Object> sampleAttributes, boolean dryRun) {
        AutomationRule rule = getRule(id);
        return engine.runManualTest(rule, entityType, entityId, sampleAttributes, dryRun);
    }

    @Transactional(readOnly = true)
    public Pagination.PageResponse<AutomationExecution> listExecutions(
            String ruleId, String status, Pagination.PageRequest pageRequest) {
        return repository.listExecutions(ruleId, status, pageRequest);
    }

    public AutomationExecution approveExecution(String executionId) {
        TimeAndIdConfiguration.requireValidId(executionId, "executionId");
        AutomationExecution exec = repository.findExecutionById(executionId)
                .orElseThrow(() -> new ResourceNotFoundException("AutomationExecution", executionId));
        if (exec.status() != ExecutionStatus.PENDING_APPROVAL) {
            throw new DomainConflictException(
                    "Execution not pending approval",
                    "Only PENDING_APPROVAL executions can be approved.");
        }
        AutomationRule rule = getRule(exec.ruleId());
        Map<String, Object> attrs = repository.findExecutionTriggerPayload(executionId);
        return engine.executeApproved(rule, exec, attrs);
    }

    @Transactional
    public AutomationExecution rejectExecution(String executionId) {
        TimeAndIdConfiguration.requireValidId(executionId, "executionId");
        AutomationExecution exec = repository.findExecutionById(executionId)
                .orElseThrow(() -> new ResourceNotFoundException("AutomationExecution", executionId));
        if (exec.status() != ExecutionStatus.PENDING_APPROVAL) {
            throw new DomainConflictException(
                    "Execution not pending approval",
                    "Only PENDING_APPROVAL executions can be rejected.");
        }
        Instant now = clock.instant();
        repository.updateExecutionStatus(
                executionId, ExecutionMode.APPROVAL_CONFIRMED, ExecutionStatus.REJECTED,
                List.of("Rejected by user."), null, now);
        return repository.findExecutionById(executionId).orElseThrow();
    }

    private static List<RuleCondition> parseConditions(List<ConditionInput> inputs) {
        if (inputs == null) return List.of();
        return inputs.stream()
                .map(c -> new RuleCondition(
                        ConditionField.parse(c.field()),
                        ConditionOperator.parse(c.operator()),
                        c.value()))
                .toList();
    }

    private static List<RuleAction> parseActions(List<ActionInput> inputs) {
        if (inputs == null) return List.of();
        return inputs.stream()
                .map(a -> new RuleAction(ActionType.parse(a.type()), a.params()))
                .toList();
    }
}
