-- DayFlow Zero Schema Migration V8: Global Search & Intelligent Navigation (Phase 11)
-- Never modify previously applied migrations (V1-V7).
-- Reuses existing FTS5 virtual table `search_index` from V1; adds derived filter metadata and local recent searches.

CREATE TABLE search_metadata (
    entity_type    TEXT NOT NULL CHECK (entity_type IN (
                       'TASK', 'COMMITMENT', 'CALENDAR_EVENT', 'REMINDER',
                       'INBOX_ITEM', 'DOCUMENT', 'BILL', 'SUBSCRIPTION',
                       'INSURANCE', 'WARRANTY', 'EXPIRING_DOCUMENT'
                   )),
    entity_id      TEXT NOT NULL,
    title          TEXT NOT NULL,
    category       TEXT NOT NULL DEFAULT '',
    status         TEXT NOT NULL DEFAULT '',
    relevant_date  TEXT,
    archived       INTEGER NOT NULL DEFAULT 0 CHECK (archived IN (0, 1)),
    route_id       TEXT NOT NULL,
    updated_at     TEXT NOT NULL,
    PRIMARY KEY (entity_type, entity_id)
);

CREATE INDEX idx_search_meta_type_archived ON search_metadata(entity_type, archived, updated_at DESC);
CREATE INDEX idx_search_meta_status        ON search_metadata(status) WHERE status != '';
CREATE INDEX idx_search_meta_category      ON search_metadata(category) WHERE category != '';
CREATE INDEX idx_search_meta_date          ON search_metadata(relevant_date) WHERE relevant_date IS NOT NULL;

CREATE TABLE search_recent_queries (
    id            TEXT PRIMARY KEY,
    query_text    TEXT NOT NULL UNIQUE COLLATE NOCASE CHECK (length(trim(query_text)) > 0),
    last_used_at  TEXT NOT NULL,
    use_count     INTEGER NOT NULL DEFAULT 1 CHECK (use_count >= 1)
);

CREATE INDEX idx_search_recent_last_used ON search_recent_queries(last_used_at DESC);
