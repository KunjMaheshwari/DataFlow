package com.dayflow.zero.automation.infrastructure;

import com.dayflow.zero.automation.domain.AutomationModels.AutomationExecution;
import com.dayflow.zero.automation.domain.AutomationModels.AutomationRule;
import com.dayflow.zero.automation.domain.AutomationModels.ExecutionMode;
import com.dayflow.zero.automation.domain.AutomationModels.ExecutionStatus;
import com.dayflow.zero.automation.domain.AutomationModels.RuleAction;
import com.dayflow.zero.automation.domain.AutomationModels.RuleCondition;
import com.dayflow.zero.automation.domain.AutomationModels.TriggerType;
import com.dayflow.zero.common.pagination.Pagination;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class AutomationRepository {

    private final JdbcTemplate jdbc;
    private final ObjectMapper objectMapper;

    public AutomationRepository(JdbcTemplate jdbc, ObjectMapper objectMapper) {
        this.jdbc = jdbc;
        this.objectMapper = objectMapper;
    }

    public void insertRule(AutomationRule rule) {
        jdbc.update("""
                INSERT INTO automation_rules (
                    id, name, description, enabled, trigger_type, conditions_json, actions_json,
                    requires_approval, execution_count, last_executed_at, last_status, created_at, updated_at
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                rule.id(), rule.name(), rule.description(), rule.enabled() ? 1 : 0,
                rule.triggerType().name(), toJson(rule.conditions()), toJson(rule.actions()),
                rule.requiresApproval() ? 1 : 0, rule.executionCount(),
                rule.lastExecutedAt() != null ? rule.lastExecutedAt().toString() : null,
                rule.lastStatus(), rule.createdAt().toString(), rule.updatedAt().toString());
    }

    public void updateRule(AutomationRule rule) {
        jdbc.update("""
                UPDATE automation_rules
                SET name = ?, description = ?, enabled = ?, trigger_type = ?,
                    conditions_json = ?, actions_json = ?, requires_approval = ?, updated_at = ?
                WHERE id = ?
                """,
                rule.name(), rule.description(), rule.enabled() ? 1 : 0, rule.triggerType().name(),
                toJson(rule.conditions()), toJson(rule.actions()),
                rule.requiresApproval() ? 1 : 0, rule.updatedAt().toString(), rule.id());
    }

    public void recordRuleRunStats(String ruleId, Instant executedAt, ExecutionStatus status) {
        jdbc.update("""
                UPDATE automation_rules
                SET execution_count = execution_count + 1,
                    last_executed_at = ?,
                    last_status = ?,
                    updated_at = ?
                WHERE id = ?
                """,
                executedAt.toString(), status.name(), executedAt.toString(), ruleId);
    }

    public void deleteRule(String id) {
        jdbc.update("DELETE FROM automation_rules WHERE id = ?", id);
    }

    public Optional<AutomationRule> findRuleById(String id) {
        List<AutomationRule> rows = jdbc.query(
                "SELECT * FROM automation_rules WHERE id = ?",
                (rs, rowNum) -> mapRule(rs), id);
        return rows.stream().findFirst();
    }

    public List<AutomationRule> listAllRules() {
        return jdbc.query(
                "SELECT * FROM automation_rules ORDER BY created_at DESC",
                (rs, rowNum) -> mapRule(rs));
    }

    public List<AutomationRule> findEnabledByTrigger(TriggerType triggerType, int limit) {
        return jdbc.query(
                "SELECT * FROM automation_rules WHERE enabled = 1 AND trigger_type = ? ORDER BY created_at ASC LIMIT ?",
                (rs, rowNum) -> mapRule(rs),
                triggerType.name(), limit);
    }

    public boolean tryClaimIdempotencyKey(String key, String ruleId, String executionId, Instant now) {
        if (key == null || key.isBlank()) return true;
        int inserted = jdbc.update(
                "INSERT OR IGNORE INTO automation_idempotency_keys (idempotency_key, rule_id, execution_id, created_at) VALUES (?, ?, ?, ?)",
                key, ruleId, executionId, now.toString());
        return inserted == 1;
    }

    public void insertExecution(AutomationExecution exec, Map<String, Object> triggerPayload) {
        jdbc.update("""
                INSERT INTO automation_executions (
                    id, rule_id, rule_name, trigger_type, trigger_entity_type, trigger_entity_id,
                    trigger_payload_json, idempotency_key, mode, status, actions_summary_json,
                    error_message, started_at, completed_at
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                exec.id(), exec.ruleId(), exec.ruleName(), exec.triggerType().name(),
                exec.triggerEntityType(), exec.triggerEntityId(),
                toJson(triggerPayload != null ? triggerPayload : Map.of()),
                exec.idempotencyKey(), exec.mode().name(), exec.status().name(),
                toJson(exec.actionsSummary()), exec.errorMessage(),
                exec.startedAt().toString(),
                exec.completedAt() != null ? exec.completedAt().toString() : null);
    }

    public void updateExecutionStatus(
            String executionId,
            ExecutionMode mode,
            ExecutionStatus status,
            List<String> actionsSummary,
            String errorMessage,
            Instant completedAt) {
        jdbc.update("""
                UPDATE automation_executions
                SET mode = ?, status = ?, actions_summary_json = ?, error_message = ?, completed_at = ?
                WHERE id = ?
                """,
                mode.name(), status.name(), toJson(actionsSummary), errorMessage,
                completedAt != null ? completedAt.toString() : null, executionId);
    }

    public Optional<AutomationExecution> findExecutionById(String id) {
        List<AutomationExecution> rows = jdbc.query(
                "SELECT * FROM automation_executions WHERE id = ?",
                (rs, rowNum) -> mapExecution(rs), id);
        return rows.stream().findFirst();
    }

    public Map<String, Object> findExecutionTriggerPayload(String id) {
        List<String> rows = jdbc.query(
                "SELECT trigger_payload_json FROM automation_executions WHERE id = ?",
                (rs, rowNum) -> rs.getString("trigger_payload_json"), id);
        if (rows.isEmpty() || rows.get(0) == null) return Map.of();
        try {
            return objectMapper.readValue(rows.get(0), new TypeReference<>() {});
        } catch (Exception e) {
            return Map.of();
        }
    }

    public Pagination.PageResponse<AutomationExecution> listExecutions(
            String ruleId,
            String status,
            Pagination.PageRequest pageRequest) {
        StringBuilder where = new StringBuilder(" WHERE 1=1");
        List<Object> params = new ArrayList<>();
        if (ruleId != null && !ruleId.isBlank()) {
            where.append(" AND rule_id = ?");
            params.add(ruleId.trim());
        }
        if (status != null && !status.isBlank()) {
            where.append(" AND status = ?");
            params.add(status.trim().toUpperCase());
        }
        Long totalObj = jdbc.queryForObject("SELECT COUNT(*) FROM automation_executions" + where, Long.class, params.toArray());
        long total = totalObj != null ? totalObj : 0L;

        List<Object> pageParams = new ArrayList<>(params);
        pageParams.add(pageRequest.size());
        pageParams.add(pageRequest.offset());
        List<AutomationExecution> items = jdbc.query(
                "SELECT * FROM automation_executions" + where + " ORDER BY started_at DESC LIMIT ? OFFSET ?",
                (rs, rowNum) -> mapExecution(rs),
                pageParams.toArray());
        return Pagination.PageResponse.of(items, pageRequest, total);
    }

    private AutomationRule mapRule(ResultSet rs) throws SQLException {
        String lastExec = rs.getString("last_executed_at");
        return new AutomationRule(
                rs.getString("id"),
                rs.getString("name"),
                rs.getString("description"),
                rs.getInt("enabled") == 1,
                TriggerType.valueOf(rs.getString("trigger_type")),
                fromJson(rs.getString("conditions_json"), new TypeReference<List<RuleCondition>>() {}, List.of()),
                fromJson(rs.getString("actions_json"), new TypeReference<List<RuleAction>>() {}, List.of()),
                rs.getInt("requires_approval") == 1,
                rs.getLong("execution_count"),
                lastExec != null ? Instant.parse(lastExec) : null,
                rs.getString("last_status"),
                Instant.parse(rs.getString("created_at")),
                Instant.parse(rs.getString("updated_at")));
    }

    private AutomationExecution mapExecution(ResultSet rs) throws SQLException {
        String completed = rs.getString("completed_at");
        return new AutomationExecution(
                rs.getString("id"),
                rs.getString("rule_id"),
                rs.getString("rule_name"),
                TriggerType.valueOf(rs.getString("trigger_type")),
                rs.getString("trigger_entity_type"),
                rs.getString("trigger_entity_id"),
                rs.getString("idempotency_key"),
                ExecutionMode.valueOf(rs.getString("mode")),
                ExecutionStatus.valueOf(rs.getString("status")),
                fromJson(rs.getString("actions_summary_json"), new TypeReference<List<String>>() {}, List.of()),
                rs.getString("error_message"),
                Instant.parse(rs.getString("started_at")),
                completed != null ? Instant.parse(completed) : null);
    }

    private String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to serialize automation JSON", e);
        }
    }

    private <T> T fromJson(String json, TypeReference<T> ref, T fallback) {
        if (json == null || json.isBlank()) return fallback;
        try {
            return objectMapper.readValue(json, ref);
        } catch (Exception e) {
            return fallback;
        }
    }
}
