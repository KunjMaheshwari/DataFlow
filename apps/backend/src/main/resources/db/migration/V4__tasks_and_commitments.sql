-- DayFlow Zero Schema Migration V4: Task Management & Personal Commitments (Phase 6)
-- Replaces unused Phase 0 task/recurrence stubs with full Phase 6 relational schema.

DROP TABLE IF EXISTS reminders;
DROP TABLE IF EXISTS recurrence_rules;
DROP TABLE IF EXISTS task_checklist_items;
DROP TABLE IF EXISTS tasks;

-- 1. Task Categories & Tags
CREATE TABLE task_categories (
    id           TEXT PRIMARY KEY,
    name         TEXT NOT NULL UNIQUE COLLATE NOCASE CHECK (length(trim(name)) > 0),
    description  TEXT NOT NULL DEFAULT '',
    created_at   TEXT NOT NULL,
    updated_at   TEXT NOT NULL
);

CREATE TABLE task_tag_definitions (
    id           TEXT PRIMARY KEY,
    name         TEXT NOT NULL UNIQUE COLLATE NOCASE CHECK (length(trim(name)) > 0),
    created_at   TEXT NOT NULL,
    updated_at   TEXT NOT NULL
);

-- 2. Tasks (Hierarchical via parent_task_id with ON DELETE RESTRICT to prevent silent subtask loss)
CREATE TABLE tasks (
    id                          TEXT PRIMARY KEY,
    title                       TEXT NOT NULL CHECK (length(trim(title)) > 0),
    description                 TEXT NOT NULL DEFAULT '',
    status                      TEXT NOT NULL DEFAULT 'TODO'
                                CHECK (status IN ('TODO', 'IN_PROGRESS', 'BLOCKED', 'COMPLETED', 'CANCELLED')),
    priority                    TEXT NOT NULL DEFAULT 'MEDIUM'
                                CHECK (priority IN ('LOW', 'MEDIUM', 'HIGH', 'URGENT')),
    due_at                      TEXT,
    start_at                    TEXT,
    estimated_duration_minutes  INTEGER CHECK (estimated_duration_minutes IS NULL OR estimated_duration_minutes > 0),
    actual_duration_minutes     INTEGER CHECK (actual_duration_minutes IS NULL OR actual_duration_minutes >= 0),
    category_id                 TEXT REFERENCES task_categories(id) ON DELETE SET NULL,
    parent_task_id              TEXT REFERENCES tasks(id) ON DELETE RESTRICT,
    source_inbox_item_id        TEXT REFERENCES inbox_items(id) ON DELETE SET NULL,
    position                    INTEGER NOT NULL DEFAULT 0,
    completed_at                TEXT,
    archived_at                 TEXT,
    created_at                  TEXT NOT NULL,
    updated_at                  TEXT NOT NULL
);

CREATE INDEX idx_tasks_status_due   ON tasks(status, due_at) WHERE archived_at IS NULL;
CREATE INDEX idx_tasks_parent       ON tasks(parent_task_id, position);
CREATE INDEX idx_tasks_category     ON tasks(category_id);
CREATE INDEX idx_tasks_source_inbox ON tasks(source_inbox_item_id) WHERE source_inbox_item_id IS NOT NULL;

CREATE TABLE task_tags (
    task_id  TEXT NOT NULL REFERENCES tasks(id) ON DELETE CASCADE,
    tag_id   TEXT NOT NULL REFERENCES task_tag_definitions(id) ON DELETE CASCADE,
    PRIMARY KEY (task_id, tag_id)
);

CREATE INDEX idx_task_tags_tag ON task_tags(tag_id);

-- 3. Task Dependencies (Prerequisite DAG enforced in SQLite + application cycle detection)
CREATE TABLE task_dependencies (
    task_id             TEXT NOT NULL REFERENCES tasks(id) ON DELETE CASCADE,
    depends_on_task_id  TEXT NOT NULL REFERENCES tasks(id) ON DELETE CASCADE,
    created_at          TEXT NOT NULL,
    PRIMARY KEY (task_id, depends_on_task_id),
    CHECK (task_id != depends_on_task_id)
);

CREATE INDEX idx_task_deps_prereq ON task_dependencies(depends_on_task_id);

-- 4. Recurring Task Rules
CREATE TABLE recurring_task_rules (
    id                  TEXT PRIMARY KEY,
    task_id             TEXT NOT NULL UNIQUE REFERENCES tasks(id) ON DELETE CASCADE,
    frequency           TEXT NOT NULL CHECK (frequency IN ('DAILY', 'WEEKLY', 'MONTHLY', 'YEARLY')),
    interval_value      INTEGER NOT NULL DEFAULT 1 CHECK (interval_value >= 1 AND interval_value <= 365),
    timezone            TEXT NOT NULL DEFAULT 'UTC',
    next_occurrence_at  TEXT,
    active              INTEGER NOT NULL DEFAULT 1 CHECK (active IN (0, 1)),
    created_at          TEXT NOT NULL,
    updated_at          TEXT NOT NULL
);

-- 5. Personal Commitments (Distinct from Tasks; optional associated_task_id & source_inbox_item_id)
CREATE TABLE commitments (
    id                    TEXT PRIMARY KEY,
    title                 TEXT NOT NULL CHECK (length(trim(title)) > 0),
    description           TEXT NOT NULL DEFAULT '',
    commitment_type       TEXT NOT NULL CHECK (commitment_type IN (
                              'BILL_PAYMENT', 'SUBSCRIPTION', 'INSURANCE', 'RENEWAL',
                              'APPOINTMENT', 'INTERVIEW', 'FOLLOW_UP', 'DOCUMENT_EXPIRY',
                              'WARRANTY', 'ASSIGNMENT', 'OTHER'
                          )),
    status                TEXT NOT NULL DEFAULT 'UPCOMING'
                          CHECK (status IN ('UPCOMING', 'COMPLETED', 'CANCELLED', 'ARCHIVED')),
    priority              TEXT NOT NULL DEFAULT 'MEDIUM'
                          CHECK (priority IN ('LOW', 'MEDIUM', 'HIGH', 'URGENT')),
    amount                REAL CHECK (amount IS NULL OR amount >= 0),
    currency              TEXT CHECK (currency IS NULL OR length(currency) = 3),
    due_at                TEXT,
    starts_at             TEXT,
    ends_at               TEXT,
    source_inbox_item_id  TEXT REFERENCES inbox_items(id) ON DELETE SET NULL,
    associated_task_id    TEXT REFERENCES tasks(id) ON DELETE SET NULL,
    notes                 TEXT NOT NULL DEFAULT '',
    completed_at          TEXT,
    archived_at           TEXT,
    created_at            TEXT NOT NULL,
    updated_at            TEXT NOT NULL
);

CREATE INDEX idx_commitments_status_due ON commitments(status, due_at);
CREATE INDEX idx_commitments_type       ON commitments(commitment_type);
CREATE INDEX idx_commitments_source     ON commitments(source_inbox_item_id) WHERE source_inbox_item_id IS NOT NULL;
CREATE INDEX idx_commitments_task       ON commitments(associated_task_id) WHERE associated_task_id IS NOT NULL;
