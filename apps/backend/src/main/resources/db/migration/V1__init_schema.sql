-- DayFlow Zero Initial Schema (Phase 0 Foundation)
-- SQLite 3 (WAL mode, foreign_keys = ON, FTS5 enabled)

-- ============================================================================
-- 1. System & Operations
-- ============================================================================

CREATE TABLE app_settings (
    key         TEXT PRIMARY KEY,
    value_json  TEXT NOT NULL,
    updated_at  TEXT NOT NULL
);

CREATE TABLE backup_history (
    id             TEXT PRIMARY KEY,
    file_path      TEXT NOT NULL,
    byte_size      INTEGER NOT NULL CHECK (byte_size >= 0),
    sha256         TEXT NOT NULL,
    trigger_type   TEXT NOT NULL CHECK (trigger_type IN ('MANUAL', 'SCHEDULED', 'PRE_MIGRATION', 'PRE_RESTORE')),
    status         TEXT NOT NULL CHECK (status IN ('SUCCESS', 'FAILED')),
    error_message  TEXT,
    created_at     TEXT NOT NULL
);

CREATE TABLE ai_jobs (
    id             TEXT PRIMARY KEY,
    job_type       TEXT NOT NULL CHECK (job_type IN ('SUMMARIZE', 'EXTRACT_TASKS', 'PARSE_CAPTURE')),
    entity_type    TEXT CHECK (entity_type IN ('TASK', 'NOTE', 'ATTACHMENT', 'INBOX')),
    entity_id      TEXT,
    model_name     TEXT NOT NULL,
    status         TEXT NOT NULL CHECK (status IN ('PENDING', 'RUNNING', 'COMPLETED', 'FAILED')),
    result_json    TEXT,
    error_message  TEXT,
    created_at     TEXT NOT NULL,
    completed_at   TEXT
);

-- ============================================================================
-- 2. Capture Module
-- ============================================================================

CREATE TABLE inbox_items (
    id                     TEXT PRIMARY KEY,
    content                TEXT NOT NULL,
    source                 TEXT NOT NULL DEFAULT 'QUICK_CAPTURE'
                           CHECK (source IN ('QUICK_CAPTURE', 'CLIPBOARD', 'FILE_DROP', 'SHORTCUT')),
    status                 TEXT NOT NULL DEFAULT 'OPEN'
                           CHECK (status IN ('OPEN', 'CONVERTED', 'ARCHIVED')),
    converted_entity_type  TEXT CHECK (converted_entity_type IN ('TASK', 'NOTE')),
    converted_entity_id    TEXT,
    created_at             TEXT NOT NULL,
    updated_at             TEXT NOT NULL
);

CREATE INDEX idx_inbox_status ON inbox_items(status, created_at);

-- ============================================================================
-- 3. Commitments Module
-- ============================================================================

CREATE TABLE projects (
    id           TEXT PRIMARY KEY,
    name         TEXT NOT NULL,
    description  TEXT NOT NULL DEFAULT '',
    color        TEXT NOT NULL DEFAULT '#64748b',
    icon         TEXT NOT NULL DEFAULT 'folder',
    sort_order   INTEGER NOT NULL DEFAULT 0,
    archived_at  TEXT,
    created_at   TEXT NOT NULL,
    updated_at   TEXT NOT NULL
);

CREATE TABLE tasks (
    id              TEXT PRIMARY KEY,
    project_id      TEXT REFERENCES projects(id) ON DELETE SET NULL,
    title           TEXT NOT NULL,
    description_md  TEXT NOT NULL DEFAULT '',
    status          TEXT NOT NULL DEFAULT 'TODO'
                    CHECK (status IN ('TODO', 'IN_PROGRESS', 'DONE', 'CANCELLED')),
    priority        TEXT NOT NULL DEFAULT 'MEDIUM'
                    CHECK (priority IN ('LOW', 'MEDIUM', 'HIGH', 'URGENT')),
    start_date      TEXT,
    due_at          TEXT,
    completed_at    TEXT,
    sort_order      INTEGER NOT NULL DEFAULT 0,
    deleted_at      TEXT,
    created_at      TEXT NOT NULL,
    updated_at      TEXT NOT NULL
);

CREATE INDEX idx_tasks_status_due ON tasks(status, due_at) WHERE deleted_at IS NULL;
CREATE INDEX idx_tasks_project ON tasks(project_id, sort_order) WHERE deleted_at IS NULL;

CREATE TABLE task_checklist_items (
    id            TEXT PRIMARY KEY,
    task_id       TEXT NOT NULL REFERENCES tasks(id) ON DELETE CASCADE,
    title         TEXT NOT NULL,
    is_completed  INTEGER NOT NULL DEFAULT 0 CHECK (is_completed IN (0, 1)),
    sort_order    INTEGER NOT NULL DEFAULT 0,
    created_at    TEXT NOT NULL,
    updated_at    TEXT NOT NULL
);

CREATE INDEX idx_checklist_task ON task_checklist_items(task_id, sort_order);

CREATE TABLE recurrence_rules (
    id                  TEXT PRIMARY KEY,
    task_id             TEXT NOT NULL UNIQUE REFERENCES tasks(id) ON DELETE CASCADE,
    rrule               TEXT NOT NULL,
    timezone            TEXT NOT NULL DEFAULT 'UTC',
    next_occurrence_at  TEXT,
    created_at          TEXT NOT NULL,
    updated_at          TEXT NOT NULL
);

CREATE TABLE reminders (
    id             TEXT PRIMARY KEY,
    task_id        TEXT NOT NULL REFERENCES tasks(id) ON DELETE CASCADE,
    remind_at      TEXT NOT NULL,
    snoozed_until  TEXT,
    status         TEXT NOT NULL DEFAULT 'PENDING'
                   CHECK (status IN ('PENDING', 'SNOOZED', 'FIRED', 'DISMISSED')),
    fired_at       TEXT,
    created_at     TEXT NOT NULL,
    updated_at     TEXT NOT NULL
);

CREATE INDEX idx_reminders_pending ON reminders(status, remind_at);

-- ============================================================================
-- 4. Knowledge Module (Notes, Tags, Links, FTS5 Search)
-- ============================================================================

CREATE TABLE notes (
    id          TEXT PRIMARY KEY,
    project_id  TEXT REFERENCES projects(id) ON DELETE SET NULL,
    title       TEXT NOT NULL,
    body_md     TEXT NOT NULL DEFAULT '',
    is_pinned   INTEGER NOT NULL DEFAULT 0 CHECK (is_pinned IN (0, 1)),
    deleted_at  TEXT,
    created_at  TEXT NOT NULL,
    updated_at  TEXT NOT NULL
);

CREATE INDEX idx_notes_project ON notes(project_id, is_pinned, updated_at) WHERE deleted_at IS NULL;

CREATE TABLE tags (
    id          TEXT PRIMARY KEY,
    parent_id   TEXT REFERENCES tags(id) ON DELETE SET NULL,
    name        TEXT NOT NULL,
    color       TEXT NOT NULL DEFAULT '#64748b',
    created_at  TEXT NOT NULL,
    UNIQUE(parent_id, name)
);

CREATE TABLE entity_tags (
    entity_type  TEXT NOT NULL CHECK (entity_type IN ('TASK', 'NOTE', 'ATTACHMENT')),
    entity_id    TEXT NOT NULL,
    tag_id       TEXT NOT NULL REFERENCES tags(id) ON DELETE CASCADE,
    created_at   TEXT NOT NULL,
    PRIMARY KEY (entity_type, entity_id, tag_id)
);

CREATE INDEX idx_entity_tags_tag ON entity_tags(tag_id, entity_type);

CREATE TABLE entity_links (
    source_type  TEXT NOT NULL CHECK (source_type IN ('TASK', 'NOTE', 'ATTACHMENT')),
    source_id    TEXT NOT NULL,
    target_type  TEXT NOT NULL CHECK (target_type IN ('TASK', 'NOTE', 'ATTACHMENT')),
    target_id    TEXT NOT NULL,
    created_at   TEXT NOT NULL,
    PRIMARY KEY (source_type, source_id, target_type, target_id)
);

CREATE VIRTUAL TABLE search_index USING fts5(
    entity_type UNINDEXED,
    entity_id UNINDEXED,
    title,
    body,
    tags_text,
    tokenize = 'unicode61 remove_diacritics 2'
);

-- ============================================================================
-- 5. Documents & OCR Module
-- ============================================================================

CREATE TABLE attachments (
    id                 TEXT PRIMARY KEY,
    original_filename  TEXT NOT NULL,
    mime_type          TEXT NOT NULL,
    byte_size          INTEGER NOT NULL CHECK (byte_size >= 0),
    sha256             TEXT NOT NULL,
    vault_rel_path     TEXT NOT NULL,
    ocr_status         TEXT NOT NULL DEFAULT 'NOT_APPLICABLE'
                       CHECK (ocr_status IN (
                           'NOT_APPLICABLE', 'PENDING', 'PROCESSING',
                           'COMPLETED', 'FAILED', 'SKIPPED_NO_ENGINE'
                       )),
    deleted_at         TEXT,
    created_at         TEXT NOT NULL
);

CREATE INDEX idx_attachments_sha256 ON attachments(sha256);

CREATE TABLE document_extractions (
    id              TEXT PRIMARY KEY,
    attachment_id   TEXT NOT NULL REFERENCES attachments(id) ON DELETE CASCADE,
    extractor_type  TEXT NOT NULL CHECK (extractor_type IN ('PDFBOX', 'TESSERACT', 'PLAIN_TEXT')),
    extracted_text  TEXT NOT NULL DEFAULT '',
    page_count      INTEGER,
    language        TEXT,
    error_message   TEXT,
    extracted_at    TEXT NOT NULL
);

CREATE INDEX idx_extractions_attachment ON document_extractions(attachment_id);
