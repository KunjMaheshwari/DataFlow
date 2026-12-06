# Database Schema — DayFlow Zero

- **Database Engine:** SQLite 3 (via `sqlite-jdbc`)
- **Migration Tool:** Flyway (`apps/backend/src/main/resources/db/migration/`)
- **Data Access Layer:** Spring JDBC (`JdbcClient` / `NamedParameterJdbcTemplate` — no Hibernate/JPA)

---

## 1. SQLite Connection & PRAGMA Configuration

Every SQLite connection initialized by the backend MUST apply the following PRAGMAs:

```sql
PRAGMA journal_mode = WAL;          -- Concurrent readers + crash-safe writes
PRAGMA synchronous = FULL;          -- Zero data loss on abrupt power/OS failure
PRAGMA foreign_keys = ON;           -- Enforce referential integrity (off by default in SQLite!)
PRAGMA busy_timeout = 5000;         -- Wait up to 5s on write contention before SQLITE_BUSY
PRAGMA temp_store = MEMORY;         -- Keep temp sort/index tables in RAM
PRAGMA cache_size = -16000;         -- ~16 MB page cache
```

### Concurrency Model
SQLite allows multiple concurrent readers in WAL mode but **only one writer at a time**.
- HikariCP is configured with `maximum-pool-size = 1` for write transactions (or a dedicated single-connection write pool + small read-only pool if needed in later phases). In Phase 1–3, a single serialized connection pool (`maximum-pool-size = 1`) completely eliminates `SQLITE_BUSY` deadlocks while easily sustaining > 5,000 local transactions/sec.

---

## 2. Schema Conventions

- **Primary Keys:** `TEXT` storing **ULID** (26-char Crockford Base32, lexicographically sortable by creation time, collision-free offline).
- **Timestamps:** `TEXT` storing UTC **ISO-8601** strings with millisecond precision (`YYYY-MM-DDTHH:MM:SS.SSSZ`), e.g. `2026-12-05T05:15:00.000Z`.
- **Dates (date-only):** `TEXT` storing `YYYY-MM-DD`.
- **Booleans:** `INTEGER` with `CHECK (col IN (0, 1))`.
- **Soft Delete / Archival:** Core user entities (`projects`, `tasks`, `notes`, `attachments`) support `archived_at` and/or `deleted_at` for safe undo/trash recovery before hard purge.

---

## 3. Entity-Relationship Diagram

```mermaid
erDiagram
    projects ||--o{ tasks : "contains"
    projects ||--o{ notes : "organizes"
    tasks ||--o{ task_checklist_items : "has"
    tasks ||--o{ reminders : "triggers"
    tasks ||--o| recurrence_rules : "repeats_by"
    tasks ||--o{ entity_links : "links_to"
    notes ||--o{ entity_links : "links_to"
    attachments ||--o{ entity_links : "attached_to"
    attachments ||--o{ document_extractions : "extracted_into"
    tags ||--o{ entity_tags : "labels"
    tags ||--o{ tags : "parent_of"
    inbox_items }o--o| tasks : "converted_to"
    inbox_items }o--o| notes : "converted_to"

    projects {
        TEXT id PK
        TEXT name
        TEXT description
        TEXT color
        TEXT icon
        INTEGER sort_order
        TEXT archived_at
        TEXT created_at
        TEXT updated_at
    }

    tasks {
        TEXT id PK
        TEXT project_id FK
        TEXT title
        TEXT description_md
        TEXT status
        TEXT priority
        TEXT start_date
        TEXT due_at
        TEXT completed_at
        INTEGER sort_order
        TEXT deleted_at
        TEXT created_at
        TEXT updated_at
    }

    task_checklist_items {
        TEXT id PK
        TEXT task_id FK
        TEXT title
        INTEGER is_completed
        INTEGER sort_order
        TEXT created_at
        TEXT updated_at
    }

    recurrence_rules {
        TEXT id PK
        TEXT task_id FK
        TEXT rrule
        TEXT timezone
        TEXT next_occurrence_at
        TEXT created_at
        TEXT updated_at
    }

    reminders {
        TEXT id PK
        TEXT task_id FK
        TEXT remind_at
        TEXT snoozed_until
        TEXT status
        TEXT fired_at
        TEXT created_at
        TEXT updated_at
    }

    inbox_items {
        TEXT id PK
        TEXT content
        TEXT source
        TEXT status
        TEXT converted_entity_type
        TEXT converted_entity_id
        TEXT created_at
        TEXT updated_at
    }

    notes {
        TEXT id PK
        TEXT project_id FK
        TEXT title
        TEXT body_md
        INTEGER is_pinned
        TEXT deleted_at
        TEXT created_at
        TEXT updated_at
    }

    tags {
        TEXT id PK
        TEXT parent_id FK
        TEXT name
        TEXT color
        TEXT created_at
    }

    entity_tags {
        TEXT entity_type PK
        TEXT entity_id PK
        TEXT tag_id PK
        TEXT created_at
    }

    attachments {
        TEXT id PK
        TEXT original_filename
        TEXT mime_type
        INTEGER byte_size
        TEXT sha256
        TEXT vault_rel_path
        TEXT ocr_status
        TEXT deleted_at
        TEXT created_at
    }

    document_extractions {
        TEXT id PK
        TEXT attachment_id FK
        TEXT extractor_type
        TEXT extracted_text
        INTEGER page_count
        TEXT language
        TEXT error_message
        TEXT extracted_at
    }

    entity_links {
        TEXT source_type PK
        TEXT source_id PK
        TEXT target_type PK
        TEXT target_id PK
        TEXT created_at
    }
```

---

## 4. Table Definitions & Relationships

### 4.1 System, Profile & Operations Tables
- **`local_profile`** *(V2__local_profile.sql)*: Singleton local personal profile (`id`, `singleton_guard UNIQUE CHECK (=1)`, `display_name`, optional `email`, `avatar_filename`, `avatar_mime_type`, `preferred_language`, `timezone`, `created_at`, `updated_at`). Never multi-user authentication.
- **`app_settings`**: Key-value store for user preferences (`key TEXT PRIMARY KEY`, `value_json TEXT NOT NULL`, `updated_at TEXT NOT NULL`), storing structured categories under `settings.{appearance,regional,general,notifications,productivity}`.
- **`backup_history`**: Audit log of local backups (`id`, `file_path`, `byte_size`, `sha256`, `trigger_type` [`MANUAL`, `SCHEDULED`, `PRE_MIGRATION`, `PRE_RESTORE`], `status` [`SUCCESS`, `FAILED`], `error_message`, `created_at`).
- **`ai_jobs`**: Optional local Ollama job log (`id`, `job_type`, `entity_type`, `entity_id`, `model_name`, `status`, `result_json`, `error_message`, `created_at`, `completed_at`).

### 4.2 Smart Inbox & Universal Capture Module (`V3__smart_inbox.sql`)
- **`inbox_items`**: Persistent local capture and extraction queue (`id`, `title`, `capture_type` [`TEXT`, `PDF`, `PNG`, `JPEG`], `original_filename`, `storage_reference`, `mime_type`, `file_size_bytes`, `sha256_checksum`, `processing_status` [`RECEIVED`, `QUEUED`, `PROCESSING`, `READY_FOR_REVIEW`, `NEEDS_OCR`, `FAILED`, `ARCHIVED`], `extracted_text`, `extracted_text_length`, `page_count`, `extraction_method`, `extraction_error_code`, `extraction_error_message`, `captured_at`, `processing_started_at`, `processing_completed_at`, `reviewed_at`, `archived_at`, `created_at`, `updated_at`).
  - Indexed on `(processing_status, captured_at DESC)`, `(capture_type, captured_at DESC)`, and partial index on `sha256_checksum WHERE sha256_checksum IS NOT NULL`.

### 4.3 Tasks & Personal Commitments Modules (`V4__tasks_and_commitments.sql`)
- **`task_categories`** & **`task_tag_definitions`**: User-defined categories (`UNIQUE COLLATE NOCASE`, `ON DELETE SET NULL` on tasks) and tags.
- **`tasks`**: Hierarchical actionable tasks (`parent_task_id ON DELETE RESTRICT`, `source_inbox_item_id ON DELETE SET NULL`, `status` in `TODO|IN_PROGRESS|BLOCKED|COMPLETED|CANCELLED`, `priority` in `LOW|MEDIUM|HIGH|URGENT`, UTC timestamps, preserved `completed_at`).
- **`task_tags`**: Many-to-many join between `tasks` and `task_tag_definitions`.
- **`task_dependencies`**: Prerequisite DAG `(task_id, depends_on_task_id)` with `CHECK (task_id != depends_on_task_id)`.
- **`recurring_task_rules`**: Deterministic recurrence configuration (`DAILY|WEEKLY|MONTHLY|YEARLY`, `interval_value`, IANA `timezone`, `next_occurrence_at`, `active`).
- **`commitments`**: Personal obligations (`commitment_type`, persisted `status` + derived `DUE`/`OVERDUE`, optional `amount`/`currency`, `due_at`/`starts_at`/`ends_at`, `source_inbox_item_id`, `associated_task_id`).

### 4.4 Knowledge Module
- **`notes`**: Markdown documents optionally linked to a project (`project_id` → `projects(id) ON DELETE SET NULL`).
- **`tags`**: Flat or nested labels (`parent_id` → `tags(id) ON DELETE SET NULL`, unique `name` per parent).
- **`entity_tags`**: Polymorphic join table linking tags to `TASK`, `NOTE`, or `ATTACHMENT` (`tag_id` → `tags(id) ON DELETE CASCADE`).
- **`entity_links`**: Polymorphic association table linking `ATTACHMENT` ↔ `TASK`/`NOTE` and `NOTE` ↔ `TASK`.

### 4.5 Documents Module
- **`attachments`**: Metadata for files stored in the content-addressed vault (`sha256` indexed for deduplication; `ocr_status` in `NOT_APPLICABLE`, `PENDING`, `PROCESSING`, `COMPLETED`, `FAILED`, `SKIPPED_NO_ENGINE`).
- **`document_extractions`**: Extracted text produced by `PDFBOX` or `TESSERACT` (`attachment_id` → `attachments(id) ON DELETE CASCADE`).

---

## 5. Full-Text Search (SQLite FTS5)

A unified virtual table `search_index` powers instant `< 100 ms` local search across tasks, notes, and extracted document text:

```sql
CREATE VIRTUAL TABLE search_index USING fts5(
    entity_type UNINDEXED,
    entity_id UNINDEXED,
    title,
    body,
    tags_text,
    tokenize = 'unicode61 remove_diacritics 2'
);
```

- **Synchronization:** Maintained transactionally by the `knowledge` module whenever a task, note, tag assignment, or document extraction is created, updated, or deleted (explicit service-layer upsert/delete within the same SQLite transaction to keep FTS5 logic testable and transparent, avoiding brittle recursive SQL triggers).
- **Querying:** Supports prefix search (`term*`), phrase queries, and BM25 ranking (`bm25(search_index, 0.0, 0.0, 5.0, 1.0, 3.0)` weighting title and tags higher than body text).

---

## 6. Indexing Strategy

Key secondary indexes defined in `V1__init_schema.sql`:
- `idx_tasks_status_due` on `tasks(status, due_at)` — powers **Today** and **Upcoming** views.
- `idx_tasks_project` on `tasks(project_id, sort_order)` — powers **Project** view.
- `idx_reminders_pending` on `reminders(status, remind_at)` — powers the local reminder scheduler tick.
- `idx_inbox_status` on `inbox_items(status, created_at)` — powers **Inbox** queue.
- `idx_notes_project` on `notes(project_id, is_pinned, updated_at)` — powers **Notes** list.
- `idx_attachments_sha256` on `attachments(sha256)` — powers content-addressed deduplication.
- `idx_entity_tags_tag` on `entity_tags(tag_id, entity_type)` — powers tag filtering.

---

## 6.5 Calendar & Reminder Engine (`V5__calendar_and_reminders.sql` — Phase 7)

- **`calendar_events`**: Independently managed personal calendar events (`id`, `title`, `description`, `starts_at`, `ends_at`, `all_day`, `timezone`, `location`, `category`, `color`, `created_at`, `updated_at`), with `CHECK(ends_at >= starts_at)` and `idx_calendar_events_range(starts_at, ends_at)`.
- **`reminders`**: Persistent local reminders (`id`, `title`, `message`, `source_type`, `source_entity_id`, `scheduled_at`, `timezone`, `schedule_kind`, `status`, `delivery_channel`, `repeat_frequency`, `repeat_interval`, `repeat_active`, `attempts`, `max_attempts`, `last_attempt_at`, `last_error`, `delivered_at`, `dismissed_at`, `snoozed_until`, `claimed_at`, `created_at`, `updated_at`), with indexed lookups on `(status, scheduled_at)`, `(status, snoozed_until)`, `(source_type, source_entity_id)`, and `(status, claimed_at)`.
- **`notifications`**: In-app Notification Center entries (`id`, `reminder_id REFERENCES reminders(id) ON DELETE SET NULL`, `title`, `body`, `source_type`, `source_entity_id`, `status`, `native_delivered`, `delivered_at`, `read_at`, `dismissed_at`, `created_at`).

## 7. Flyway Migration Rules

1. Migrations live in `apps/backend/src/main/resources/db/migration/` using `V<number>__<snake_case_description>.sql`.
2. **Never edit an already-released migration file.** Always create a new versioned migration.
3. Because SQLite has limited `ALTER TABLE` support, destructive column changes use the standard SQLite 12-step table-rebuild pattern inside a transaction with `PRAGMA foreign_keys = OFF` temporarily guarded by `PRAGMA foreign_key_check`.
4. Before Flyway runs on startup, if pending migrations exist, the backend creates an automatic `PRE_MIGRATION` backup snapshot.

---

## 5. Phase 9 Tables (`V6__personal_admin.sql`)

| Table | Purpose | Key Indexes & Foreign Keys |
| :--- | :--- | :--- |
| `admin_bills` | Recurring/one-off bills with integer minor-unit amounts (`amount_minor`, `currency`) | `attachment_id -> attachments(id)`, `linked_commitment_id -> commitments(id)`, `linked_reminder_id -> reminders(id)`; `idx_admin_bills_due_status` |
| `admin_bill_payments` | Transactional manual bill payment history (`amount_paid_minor`, `payment_date`, `reference_id`) | `bill_id -> admin_bills(id) ON DELETE CASCADE`; `idx_admin_bill_payments_bill_date` |
| `admin_subscriptions` | Recurring subscriptions (`cost_minor`, `billing_frequency`, `next_renewal_date`, `auto_renew`) | `linked_commitment_id -> commitments(id)`, `linked_reminder_id -> reminders(id)`; `idx_admin_subscriptions_status_renewal` |
| `admin_insurance_policies` | Insurance policies (`coverage_type`, `premium_minor`, `start_date`, `expiration_date`) | `attachment_id -> attachments(id)`, `linked_commitment_id`, `linked_reminder_id`; `idx_admin_insurance_expiration` |
| `admin_warranties` | Product warranties (`purchase_date`, `warranty_start_date`, `warranty_expiration_date`) | `attachment_id -> attachments(id)`, `linked_reminder_id -> reminders(id)`; `idx_admin_warranties_expiration` |
| `admin_expiring_documents` | Expiring documents (`document_category`, `issue_date`, `expiration_date`) | `attachment_id -> attachments(id)`, `linked_reminder_id -> reminders(id)`; `idx_admin_documents_expiration` |

---

## 6. Phase 10 Tables (`V7__documents_knowledge.sql`)

| Table | Purpose | Key Indexes & Foreign Keys |
| :--- | :--- | :--- |
| `document_folders` | Hierarchical document folders | `parent_folder_id -> document_folders(id) ON DELETE RESTRICT`; `idx_document_folders_parent` |
| `document_categories` | 11 seeded system categories + custom categories | `UNIQUE COLLATE NOCASE` on `name` |
| `documents` | Persistent library document metadata (`display_name`, `is_starred`, `archived_at`) | `folder_id`, `category_id`, `source_inbox_item_id`; `idx_documents_folder`, `idx_documents_starred`, `idx_documents_recent` |
| `document_versions` | Immutable document version blobs (`storage_ref`, `sha256_checksum`, `file_size_bytes`) | `document_id -> documents(id) ON DELETE CASCADE`; `idx_doc_versions_sha256` |
| `document_tags` / `document_tag_assignments` | Normalized many-to-many document tags | `document_id`, `tag_id` |
| `document_extraction_metadata` | Extracted text, status, method, page count | `document_id -> documents(id) ON DELETE CASCADE` |
| `document_references` | Cross-module links (`TASK`, `COMMITMENT`, `BILL`, `SUBSCRIPTION`, `INSURANCE`, `WARRANTY`, `EXPIRING_DOCUMENT`, `INBOX_ITEM`) | `UNIQUE(document_id, target_type, target_id)`; `idx_doc_refs_target` |
| `document_audit_log` | Lightweight metadata & version audit trail | `idx_doc_audit_doc` |

---

## 7. Phase 11 Tables (`V8__global_search.sql`)

| Table | Purpose | Key Indexes |
| :--- | :--- | :--- |
| `search_metadata` | Derived non-sensitive filter/display metadata paired 1:1 with FTS5 `search_index` across all 11 entity types | `PRIMARY KEY (entity_type, entity_id)`, `idx_search_meta_type_archived`, `idx_search_meta_status`, `idx_search_meta_category`, `idx_search_meta_date` |
| `search_recent_queries` | Local bounded recent search history (max 15 queries) | `UNIQUE COLLATE NOCASE` on `query_text`, `idx_search_recent_last_used` |

---

## 8. Phase 12 Tables (`V9__local_automation.sql`)

| Table | Purpose | Key Indexes |
| :--- | :--- | :--- |
| `automation_rules` | Deterministic local workflow rules (`trigger_type`, `conditions_json`, `actions_json`, `requires_approval`, run stats) | `idx_automation_rules_trigger` (`enabled`, `trigger_type`) |
| `automation_executions` | Auditable execution history (`AUTOMATIC`, `MANUAL_TEST`, `APPROVAL_CONFIRMED`; `SUCCEEDED`, `PENDING_APPROVAL`, `FAILED`, `SKIPPED`, `REJECTED`) | `idx_automation_exec_rule`, `idx_automation_exec_status` |
| `automation_idempotency_keys` | Deduplication keys preventing duplicate automatic rule executions | `PRIMARY KEY (idempotency_key)` |

*(Optional Local AI configuration is stored in existing `app_settings` under `settings.ai`; Productivity Analytics uses read-only SQL aggregations over existing authoritative tables.)*
