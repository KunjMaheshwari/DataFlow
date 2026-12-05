-- DayFlow Zero Schema Migration V2: Local Personal Profile (Phase 4)
-- Single local personal workspace profile (not multi-user authentication).

CREATE TABLE local_profile (
    id                  TEXT PRIMARY KEY,
    singleton_guard     INTEGER NOT NULL DEFAULT 1 UNIQUE CHECK (singleton_guard = 1),
    display_name        TEXT NOT NULL CHECK (length(trim(display_name)) > 0),
    email               TEXT,
    avatar_filename     TEXT,
    avatar_mime_type    TEXT,
    preferred_language  TEXT NOT NULL DEFAULT 'en',
    timezone            TEXT NOT NULL DEFAULT 'UTC',
    created_at          TEXT NOT NULL,
    updated_at          TEXT NOT NULL
);
