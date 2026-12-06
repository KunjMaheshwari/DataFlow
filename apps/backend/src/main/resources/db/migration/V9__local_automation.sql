-- DayFlow Zero Schema Migration V9: Local Workflow Automation (Phase 12 Component C)
-- Never modify previously applied migrations (V1-V8).
-- Stores validated, deterministic local automation rules, execution history, and idempotency keys.

CREATE TABLE automation_rules (
    id                 TEXT PRIMARY KEY,
    name               TEXT NOT NULL CHECK (length(trim(name)) > 0 AND length(name) <= 120),
    description        TEXT NOT NULL DEFAULT '',
    enabled            INTEGER NOT NULL DEFAULT 1 CHECK (enabled IN (0, 1)),
    trigger_type       TEXT NOT NULL CHECK (trigger_type IN (
                           'TASK_CREATED', 'TASK_COMPLETED', 'TASK_OVERDUE',
                           'COMMITMENT_CREATED', 'COMMITMENT_APPROACHING_DEADLINE', 'COMMITMENT_OVERDUE',
                           'DOCUMENT_ADDED', 'INBOX_ITEM_READY_FOR_REVIEW',
                           'REMINDER_DELIVERED', 'DAILY_SCHEDULED'
                       )),
    conditions_json    TEXT NOT NULL DEFAULT '[]',
    actions_json       TEXT NOT NULL DEFAULT '[]',
    requires_approval  INTEGER NOT NULL DEFAULT 0 CHECK (requires_approval IN (0, 1)),
    execution_count    INTEGER NOT NULL DEFAULT 0 CHECK (execution_count >= 0),
    last_executed_at   TEXT,
    last_status        TEXT,
    created_at         TEXT NOT NULL,
    updated_at         TEXT NOT NULL
);

CREATE INDEX idx_automation_rules_trigger ON automation_rules(enabled, trigger_type);

CREATE TABLE automation_executions (
    id                   TEXT PRIMARY KEY,
    rule_id              TEXT NOT NULL REFERENCES automation_rules(id) ON DELETE CASCADE,
    rule_name            TEXT NOT NULL,
    trigger_type         TEXT NOT NULL,
    trigger_entity_type  TEXT NOT NULL DEFAULT '',
    trigger_entity_id    TEXT NOT NULL DEFAULT '',
    trigger_payload_json TEXT NOT NULL DEFAULT '{}',
    idempotency_key      TEXT,
    mode                 TEXT NOT NULL CHECK (mode IN ('AUTOMATIC', 'MANUAL_TEST', 'APPROVAL_CONFIRMED')),
    status               TEXT NOT NULL CHECK (status IN ('SUCCEEDED', 'PENDING_APPROVAL', 'FAILED', 'SKIPPED', 'REJECTED')),
    actions_summary_json TEXT NOT NULL DEFAULT '[]',
    error_message        TEXT,
    started_at           TEXT NOT NULL,
    completed_at         TEXT
);

CREATE INDEX idx_automation_exec_rule   ON automation_executions(rule_id, started_at DESC);
CREATE INDEX idx_automation_exec_status ON automation_executions(status, started_at DESC);

CREATE TABLE automation_idempotency_keys (
    idempotency_key TEXT PRIMARY KEY,
    rule_id         TEXT NOT NULL REFERENCES automation_rules(id) ON DELETE CASCADE,
    execution_id    TEXT NOT NULL,
    created_at      TEXT NOT NULL
);
