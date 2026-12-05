-- DayFlow Zero Schema Migration V5: Personal Calendar & Intelligent Reminder Engine (Phase 7)
-- Never modify previously applied migrations (V1-V4).

-- 1. Independent Personal Calendar Events
CREATE TABLE calendar_events (
    id           TEXT PRIMARY KEY,
    title        TEXT NOT NULL CHECK (length(trim(title)) > 0),
    description  TEXT NOT NULL DEFAULT '',
    starts_at    TEXT NOT NULL,
    ends_at      TEXT NOT NULL,
    all_day      INTEGER NOT NULL DEFAULT 0 CHECK (all_day IN (0, 1)),
    timezone     TEXT NOT NULL DEFAULT 'UTC',
    location     TEXT NOT NULL DEFAULT '',
    category     TEXT NOT NULL DEFAULT '',
    color        TEXT NOT NULL DEFAULT '',
    created_at   TEXT NOT NULL,
    updated_at   TEXT NOT NULL,
    CHECK (ends_at >= starts_at)
);

CREATE INDEX idx_calendar_events_range ON calendar_events(starts_at, ends_at);

-- 2. Persistent Local Reminders
-- Persisted statuses:
--   SCHEDULED  : waiting for scheduled_at
--   PROCESSING : claimed by scheduler for delivery (recovered if stale after restart)
--   DELIVERED  : delivered to notification center / native adapter
--   DISMISSED  : explicitly dismissed by user
--   SNOOZED    : postponed until snoozed_until
--   FAILED     : exhausted retry attempts or unrecoverable failure
--   CANCELLED  : cancelled by user or source entity deletion/archival
-- Derived status:
--   DUE        : SCHEDULED with scheduled_at <= now, or SNOOZED with snoozed_until <= now
CREATE TABLE reminders (
    id                TEXT PRIMARY KEY,
    title             TEXT NOT NULL CHECK (length(trim(title)) > 0),
    message           TEXT NOT NULL DEFAULT '',
    source_type       TEXT NOT NULL
                      CHECK (source_type IN ('TASK', 'TASK_DEADLINE', 'COMMITMENT', 'CALENDAR_EVENT', 'CUSTOM')),
    source_entity_id  TEXT,
    scheduled_at      TEXT NOT NULL,
    timezone          TEXT NOT NULL DEFAULT 'UTC',
    schedule_kind     TEXT NOT NULL DEFAULT 'FIXED_INSTANT'
                      CHECK (schedule_kind IN ('FIXED_INSTANT', 'WALL_CLOCK', 'DATE_ONLY')),
    status            TEXT NOT NULL DEFAULT 'SCHEDULED'
                      CHECK (status IN ('SCHEDULED', 'PROCESSING', 'DELIVERED', 'DISMISSED', 'SNOOZED', 'FAILED', 'CANCELLED')),
    delivery_channel  TEXT NOT NULL DEFAULT 'BOTH'
                      CHECK (delivery_channel IN ('IN_APP', 'NATIVE_DESKTOP', 'BOTH')),
    repeat_frequency  TEXT CHECK (repeat_frequency IS NULL OR repeat_frequency IN ('DAILY', 'WEEKLY', 'MONTHLY', 'YEARLY')),
    repeat_interval   INTEGER NOT NULL DEFAULT 1 CHECK (repeat_interval >= 1 AND repeat_interval <= 365),
    repeat_active     INTEGER NOT NULL DEFAULT 0 CHECK (repeat_active IN (0, 1)),
    attempts          INTEGER NOT NULL DEFAULT 0 CHECK (attempts >= 0),
    max_attempts      INTEGER NOT NULL DEFAULT 3 CHECK (max_attempts >= 1 AND max_attempts <= 10),
    last_attempt_at   TEXT,
    last_error        TEXT,
    delivered_at      TEXT,
    dismissed_at      TEXT,
    snoozed_until     TEXT,
    claimed_at        TEXT,
    created_at        TEXT NOT NULL,
    updated_at        TEXT NOT NULL,
    CHECK (status != 'SNOOZED' OR snoozed_until IS NOT NULL)
);

CREATE INDEX idx_reminders_due        ON reminders(status, scheduled_at);
CREATE INDEX idx_reminders_snoozed    ON reminders(status, snoozed_until) WHERE snoozed_until IS NOT NULL;
CREATE INDEX idx_reminders_source     ON reminders(source_type, source_entity_id) WHERE source_entity_id IS NOT NULL;
CREATE INDEX idx_reminders_processing ON reminders(status, claimed_at) WHERE status = 'PROCESSING';

-- 3. In-App Notification Center (Distinct from Reminder Scheduling)
CREATE TABLE notifications (
    id                TEXT PRIMARY KEY,
    reminder_id       TEXT REFERENCES reminders(id) ON DELETE SET NULL,
    title             TEXT NOT NULL CHECK (length(trim(title)) > 0),
    body              TEXT NOT NULL DEFAULT '',
    source_type       TEXT NOT NULL
                      CHECK (source_type IN ('TASK', 'TASK_DEADLINE', 'COMMITMENT', 'CALENDAR_EVENT', 'CUSTOM')),
    source_entity_id  TEXT,
    status            TEXT NOT NULL DEFAULT 'UNREAD'
                      CHECK (status IN ('UNREAD', 'READ', 'DISMISSED')),
    native_delivered  INTEGER NOT NULL DEFAULT 0 CHECK (native_delivered IN (0, 1)),
    delivered_at      TEXT NOT NULL,
    read_at           TEXT,
    dismissed_at      TEXT,
    created_at        TEXT NOT NULL
);

CREATE INDEX idx_notifications_status_delivered ON notifications(status, delivered_at DESC);
CREATE INDEX idx_notifications_reminder         ON notifications(reminder_id) WHERE reminder_id IS NOT NULL;
