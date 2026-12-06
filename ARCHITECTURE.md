# System Architecture — DayFlow Zero

- **Status:** Phase 0 Foundation
- **Architecture Style:** Local-First Desktop Shell + Local Modular Monolith Backend
- **ADRs:** See [docs/adr/README.md](./docs/adr/README.md) for detailed decision rationale.

---

## 1. Architectural Overview

DayFlow Zero uses a **two-process local desktop architecture**:

1. **Desktop Shell (`apps/desktop`)**: Built with **Tauri 2** (Rust native host) + **React 19 / TypeScript / Vite / Tailwind CSS / shadcn/ui** (WebView UI). Responsible for window management, OS notifications, global shortcuts, system tray, native file dialogs, and backend process supervision.
2. **Local Backend (`apps/backend`)**: A single **Java 21 + Spring Boot** modular monolith running as a supervised child process bound exclusively to `127.0.0.1` on an ephemeral port. Responsible for domain logic, SQLite persistence (via **Spring JDBC** + **Flyway**), full-text search (FTS5), reminder scheduling, PDF text extraction (**Apache PDFBox**), local OCR (**Tesseract CLI**), backup/restore, and optional local AI (**Ollama**).

There are **no microservices**, **no external database servers**, and **no cloud services**.

```mermaid
flowchart TB
    subgraph Desktop["Desktop Process (Tauri 2 / Rust + WebView)"]
        UI["React + TypeScript + Tailwind + shadcn/ui"]
        IPC["Tauri IPC Bridge (Commands & Events)"]
        Supervisor["Rust Backend Supervisor & Lifecycle Manager"]
        OS["OS Integrations (Tray, Notifications, Shortcuts, File Dialogs)"]
    end

    subgraph Backend["Local Backend Process (Java 21 / Spring Boot Modular Monolith)"]
        SecFilter["Security Filter (Loopback + Per-Launch Bearer Token)"]
        API["REST Controllers (/api/v1/*)"]
        subgraph Modules["Internal Domain Modules (Package-Enforced)"]
            Capture["capture"]
            Commitments["commitments"]
            Knowledge["knowledge"]
            Documents["documents"]
            AI["ai (optional)"]
            Backup["backup"]
            System["system"]
        end
        EventBus["In-Process Spring ApplicationEventPublisher"]
        Scheduler["Local Reminder & Backup Scheduler"]
    end

    subgraph Storage["Local User Data Directory (DAYFLOW_DATA_DIR)"]
        DB[("SQLite 3 (WAL + FTS5)\ndayflow.db")]
        Vault["Content-Addressed File Vault\nvault/<sha256-prefix>/<sha256>"]
        Backups["Local Backup Archives\nbackups/*.dayflow-backup.zip"]
    end

    subgraph ExternalLocal["Optional Local Host Runtimes"]
        Tesseract["Tesseract OCR CLI (subprocess)"]
        Ollama["Ollama Local API (127.0.0.1:11434)"]
    end

    UI <--> IPC
    IPC <--> Supervisor
    IPC <--> OS
    UI -- "HTTP/JSON on 127.0.0.1:<ephemeral-port>\nX-DayFlow-Token" --> SecFilter
    SecFilter --> API
    API --> Modules
    Modules <--> EventBus
    Scheduler --> Commitments
    Scheduler --> Backup
    Modules --> DB
    Documents --> Vault
    Documents -. "optional subprocess" .-> Tesseract
    AI -. "optional loopback HTTP" .-> Ollama
    Backup --> Backups
```

---

## 2. Module Boundaries and Integration Contracts

### 2.1 Backend Modular Monolith (`apps/backend`)

All backend code lives in a single Spring Boot deployable under `com.dayflow.zero.*`. Modules communicate **only** through:
1. Public module service interfaces (`*.api` or `*Service` entrypoints), or
2. In-process domain events via Spring's `ApplicationEventPublisher` (decoupled, synchronous or `@TransactionalEventListener`).

Direct cross-module repository/table writes are **forbidden** and enforced via ArchUnit tests (`ModuleBoundaryArchTest`). Each module follows the `api / application / domain / infrastructure` layered convention documented in [docs/backend/BACKEND_ENGINEERING_STANDARDS.md](./docs/backend/BACKEND_ENGINEERING_STANDARDS.md).

| Module Package | Owns Tables | Public Contract / Responsibilities | Allowed Dependencies |
| :--- | :--- | :--- | :--- |
| `common` | *(none)* | ULID/UUIDv7 IDs, `Clock`, `ApiError`, pagination, JSON/time utilities | None (shared kernel) |
| `security` | *(none)* | Loopback enforcement, per-launch session token validation, CORS lockdown | `common` |
| `system` | `app_settings`, `flyway_schema_history` *(read-only, Flyway-managed)* | Health/readiness endpoint, graceful shutdown endpoint, app settings, environment diagnostics (Tesseract/Ollama detection) | `common` |
| `capture` | `inbox_items` | Quick capture intake, inbox triage, conversion to tasks/notes | `common`, `commitments` (API), `knowledge` (API) |
| `commitments` | `projects`, `tasks`, `task_checklist_items`, `reminders`, `recurrence_rules` | Tasks, projects, subtasks, RRULE expansion, reminder scheduling & notification event emission | `common`, `knowledge` (tag API) |
| `knowledge` | `notes`, `tags`, `entity_tags`, `search_index` (FTS5) | Markdown notes, tagging across entities, unified FTS5 search query & indexing listener | `common` |
| `documents` | `attachments`, `document_extractions` | Content-addressed vault storage, Apache PDFBox extraction, Tesseract OCR subprocess orchestration | `common`, `knowledge` (emits text-extracted events) |
| `ai` | `ai_jobs` | Optional Ollama HTTP client, model listing, summarization, action-item extraction (read-only suggestions) | `common`, `system` (settings) |
| `backup` | `backup_history` | Online SQLite `VACUUM INTO` snapshots, vault bundling, SHA-256 manifest verification, restore & Markdown/JSON export | `common`, `system` |

### 2.2 Desktop Frontend Modules (`apps/desktop/src`)

| Directory | Responsibility |
| :--- | :--- |
| `src/lib/api/` | Typed HTTP client reading base URL + session token from Tauri IPC; handles retries, error envelopes, and SSE/polling for reminder events |
| `src/lib/tauri/` | Typed wrappers around Tauri `invoke()` commands (native file picker, OS notification trigger, backend status, reveal in Finder/Explorer) |
| `src/components/ui/` | Reusable shadcn/ui primitives (Radix UI + Tailwind CSS) |
| `src/features/capture/` | Quick-capture modal & Inbox triage view |
| `src/features/commitments/` | Today, Upcoming, Projects, Task detail drawer, Recurrence picker |
| `src/features/knowledge/` | Markdown note editor, tag manager, command-palette global search |
| `src/features/documents/` | Attachment uploader, PDF/image preview, OCR status badge |
| `src/features/ai/` | Optional AI assistant drawer & Ollama settings panel (hidden/disabled cleanly when off) |
| `src/features/settings/` | Preferences, Backup/Restore wizard, Data Export, Diagnostics |

### 2.3 Integration Contracts

1. **Frontend ↔ Backend Contract:** Defined canonically in [packages/contracts/openapi.yaml](./packages/contracts/openapi.yaml) and documented in [API_REFERENCE.md](./API_REFERENCE.md). All endpoints are versioned under `/api/v1/*`.
2. **Frontend ↔ Tauri Rust Host Contract:** Strictly scoped IPC commands (`get_backend_connection`, `show_notification`, `pick_files`, `open_data_dir`, `restart_backend`). No raw shell execution is exposed to the WebView.
3. **Backend ↔ Tauri Reminder Delivery:** The backend exposes a loopback Server-Sent Events (SSE) stream `GET /api/v1/events/stream` for real-time reminder alerts, OCR completion, and backup progress. The desktop shell listens and dispatches native OS notifications.
4. **Backend ↔ External Local Tools:**
   - **Tesseract OCR:** Executed via `ProcessBuilder` with explicit argument arrays (never via shell interpolation), strict per-page timeout (default 30s), and bounded memory/concurrency (max 1–2 worker threads).
   - **Ollama:** Accessed via Java 21 `java.net.http.HttpClient` with explicit connect (2s) and read (60s) timeouts, disabled by default.

---

## 3. Desktop Application Lifecycle

The Tauri Rust host acts as the **process supervisor** for the local Java backend. Users never start a server manually.

```mermaid
sequenceDiagram
    participant User
    participant Tauri as Tauri Rust Host
    participant Lock as Single-Instance Lock
    participant JVM as Java 21 Backend
    participant DB as SQLite + Flyway
    participant WebView as React UI

    User->>Tauri: Launch DayFlow Zero
    Tauri->>Lock: Acquire OS single-instance lock
    alt Already Running
        Lock-->>Tauri: Focus existing window & exit new instance
    end
    Tauri->>Tauri: Generate 256-bit CSPRNG session token
    Tauri->>Tauri: Resolve DAYFLOW_DATA_DIR & JRE path
    Tauri->>JVM: Spawn child process (server.port=0, token via stdin/env)
    JVM->>DB: Open SQLite (WAL mode) & run Flyway migrations
    JVM->>JVM: Bind 127.0.0.1:<ephemeral-port>
    JVM-->>Tauri: Emit READY JSON line on stdout {port, pid, version}
    Tauri->>JVM: Verify GET /api/v1/system/health with token
    Tauri->>WebView: Reveal main window & supply {baseUrl, token} via IPC
    WebView->>JVM: Open SSE /api/v1/events/stream & load workspace

    Note over Tauri,JVM: Runtime Supervision (Health Watchdog)
    loop Every 15s
        Tauri->>JVM: Heartbeat / child exit check
        alt Unexpected Crash
            Tauri->>WebView: Emit backend-crashed event
            Tauri->>JVM: Auto-restart (max 3 retries w/ backoff)
        end
    end

    User->>Tauri: Quit Application
    Tauri->>JVM: POST /api/v1/system/shutdown (authenticated)
    JVM->>DB: Checkpoint WAL & close connection pool
    JVM-->>Tauri: Exit 0 (within 5s grace period)
    alt Timeout (>5s)
        Tauri->>JVM: SIGTERM -> SIGKILL fallback
    end
    Tauri->>Lock: Release lock & exit
```

### Lifecycle Guarantees
- **Single-Instance Enforcement:** Uses `tauri-plugin-single-instance` plus an OS file lock in `DAYFLOW_DATA_DIR/dayflow.lock` so two backend processes can never fight over SQLite write locks.
- **Orphan Process Prevention:** The Java backend receives the parent Tauri PID (`--dayflow.parent-pid=<pid>`) and monitors stdin EOF + parent PID liveness. If the Tauri host is killed abruptly (`SIGKILL`), the backend detects stdin close within 2 seconds and initiates clean shutdown.
- **Bundled vs. System JRE:** Release builds bundle a minimal `jlink`-trimmed Eclipse Temurin Java 21 runtime (~45–60 MB) inside the Tauri application bundle so end users do not need Java pre-installed. Development mode uses the developer's local JDK.
- **System Tray Behavior:** Closing the main window minimizes to the system tray (configurable) so local reminders continue firing; explicit "Quit" terminates both processes cleanly.

---

## 4. Local Data Directory Layout

Default OS-standard locations (overridable via `DAYFLOW_DATA_DIR`):
- **macOS:** `~/Library/Application Support/DayFlowZero/`
- **Windows:** `%LOCALAPPDATA%\DayFlowZero\`
- **Linux:** `${XDG_DATA_HOME:-~/.local/share}/dayflow-zero/`

```text
DAYFLOW_DATA_DIR/
├── db/
│   ├── dayflow.db            # Primary SQLite database
│   ├── dayflow.db-wal        # Write-Ahead Log
│   └── dayflow.db-shm        # Shared-memory index
├── vault/
│   └── <2-char-sha-prefix>/
│       └── <full-sha256>     # Immutable content-addressed attachment blobs
├── backups/
│   └── dayflow-backup-YYYYMMDD-HHMMSS.zip
├── logs/
│   ├── backend.log           # Rolling logs (max 5 files x 5 MB)
│   └── desktop.log
└── dayflow.lock              # Single-instance advisory lock file
```

---

## 5. Backup and Recovery Requirements

### 5.1 Backup Format (`.dayflow-backup.zip`)
Every backup archive is a standard ZIP file containing:
1. `manifest.json` — Backup format version, app version, Flyway schema version, UTC timestamp, file count, and SHA-256 checksums for every file in the archive.
2. `db/dayflow.db` — A consistent, self-contained SQLite snapshot produced via `VACUUM INTO '<temp-path>'` (never a raw file copy of a live WAL database).
3. `vault/<prefix>/<sha256>` — All referenced attachment blobs (or delta-skipped in incremental mode if added later; v1 uses full self-contained snapshots for reliability).

### 5.2 Automated & Manual Backup Policy
- **Pre-Migration Safety Backup:** Before Flyway applies any new schema migration on app upgrade, the backend automatically snapshots `dayflow.db` to `backups/pre-migration-<version>-<timestamp>.db`.
- **Scheduled Local Backups:** Enabled by default (daily at idle or on first launch of the day), retaining the last 7 daily and 4 weekly backups (configurable).
- **External Folder Target:** Users may point automated backups to a secondary local folder (e.g., an external USB drive or user-managed synced folder) without DayFlow Zero ever integrating proprietary cloud SDKs.
- **Integrity Verification:** Immediately after creating a snapshot, the backend runs `PRAGMA integrity_check;` on the snapshot copy before finalizing the archive.

### 5.3 Recovery & Restore Workflow
1. User selects a `.dayflow-backup.zip` archive via native file picker.
2. Backend extracts to a temporary staging directory, verifies `manifest.json` SHA-256 checksums, validates `PRAGMA integrity_check`, and checks that the backup's Flyway schema version is `<=` the current app's schema version (older backups are automatically migrated forward after restore).
3. Backend creates a mandatory **pre-restore rollback snapshot** of the current workspace.
4. Backend pauses background workers, closes the SQLite connection pool, atomically swaps `db/dayflow.db` and missing `vault/` blobs, reopens the pool, runs Flyway if migrating an older backup, and signals the desktop UI to reload.
5. If any step fails, the rollback snapshot is restored automatically.

### 5.4 Portable Export (Anti-Lock-In)
Independent of binary backups, users can export their entire workspace to a plain folder/ZIP containing:
- `tasks.json`, `projects.json`, `tags.json`
- `notes/<slug>-<id>.md` (with YAML frontmatter)
- `attachments/<original-filename>`

---

## 6. Phase 9 Personal Admin Module (`com.dayflow.zero.personaladmin`)

- **Role:** Local-first tracking for bills, bill payment history, recurring subscriptions, insurance policies, product warranties, and expiring documents.
- **Module Boundaries:** `personaladmin` uses `Commitments` (`CommitmentService`), `Reminders` (`ReminderService`), `System` (`SettingsService`), and `Tasks` (`RecurrenceFrequency`) solely through domain/application APIs; `dashboard` reads `PersonalAdminService.getOverview(...)` for `PersonalAdminSnapshot`. Cross-module `infrastructure` access is blocked by `ModuleBoundaryArchTest`.

---

## 7. Phase 10 Documents Module (`com.dayflow.zero.documents`)

- **Role:** Persistent local document library with folders, categories, normalized tags, immutable version history, offline previews, FTS5 search, and cross-module relationships.
- **Module Boundaries:** `documents` reuses `InboxService.extractFile(...)` and validates cross-module links via `TaskService`, `CommitmentService`, `PersonalAdminService`, and `InboxService` application interfaces. Cross-module `infrastructure` access is blocked by `ModuleBoundaryArchTest`.

---

## 8. Phase 11 Global Search Module (`com.dayflow.zero.search`)

- **Role:** Unified offline SQLite FTS5 search, deterministic ranking, composable filtering, recent search history, and reconciliation across all 11 entity types.
- **Module Boundaries:** Feature modules publish `common.events.DomainEntityEvents.SearchIndexUpsertEvent` / `SearchIndexRemoveEvent` synchronously inside their transactions; `search` listens via `SearchIndexEventListener` and reconciles via application-layer services. Cross-module `infrastructure` access is blocked by `ModuleBoundaryArchTest`.

---

## 9. Phase 12 Intelligence, Analytics & Automation Modules

- **Optional Local AI (`com.dayflow.zero.ai`):** Provider abstraction (`NoAiProvider` default + loopback-only `OllamaAiProvider`) backed by `settings.ai` in `app_settings`. Strictly read-only suggestions requiring user approval; zero cloud APIs.
- **Productivity Analytics (`com.dayflow.zero.dashboard`):** Extends the dashboard module with deterministic, timezone/DST-aware SQLite aggregations (`/api/v1/analytics/*`). Zero AI involvement.
- **Local Workflow Automation (`com.dayflow.zero.automation`):** Deterministic allowlisted rule engine listening to `DomainEntityEvents.AutomationTriggerEvent` with `ThreadLocal` recursion guards, persisted idempotency keys, approval gates, and auditable execution logs (`V9__local_automation.sql`). All infrastructure boundaries are enforced by `ModuleBoundaryArchTest` (`19/19` rules).

---

## 10. Phase 13 Backup & Disaster Recovery Module (`com.dayflow.zero.backup`)

- **Role:** Transactionally consistent local backups (`SQLite VACUUM INTO` + `vault/**` ZIP with SHA-256 `manifest.json`), integrity/FK validation, scheduled retention cleanup (`settings.backup`), and safe disaster recovery with `PRE_RESTORE` snapshot, POSIX-atomic DB swap, automatic rollback on error, and FTS5 reconciliation. Reuses `V1` `backup_history` table.
