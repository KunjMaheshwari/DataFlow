# Product Requirements Document (PRD) — DayFlow Zero

- **Status:** Phase 0 Foundation (Approved for Architecture Validation)
- **Product Name:** DayFlow Zero
- **License:** Apache-2.0
- **Target Platforms:** macOS (Apple Silicon & Intel), Windows (x64), Linux (x64 & arm64)

---

## 1. Product Vision

**DayFlow Zero** is a free, open-source, local-first desktop productivity platform that helps people capture, organize, remember, and complete everyday commitments.

Modern productivity tools increasingly trap personal commitments behind recurring subscriptions, mandatory cloud accounts, proprietary sync formats, and opaque AI upsells. DayFlow Zero reverses this model: it runs entirely on the user's computer, stores all data in open local formats, works 100% offline, and offers optional local AI acceleration without ever requiring paid APIs, hosted databases, cloud storage, or mandatory external services.

---

## 2. Core Principles (Non-Negotiable Constraints)

1. **Zero Mandatory Recurring Costs:** Every feature must operate without paid API keys, subscriptions, or hosted infrastructure.
2. **Local-First Data Architecture:** The local SQLite database and local file vault are the sole sources of truth.
3. **Offline-First Functionality:** All core workflows operate with zero network connectivity; no feature may silently phone home.
4. **Optional Local AI:** AI features integrate strictly with a user-controlled local Ollama runtime and are 100% opt-in. Removing Ollama must never break or degrade core workflows.
5. **Complete Data Ownership:** Users can inspect, back up, restore, and export their entire workspace to standard open formats (SQLite, JSON, Markdown) at any time.
6. **No Mandatory Account Registration:** First launch lands directly in a ready-to-use workspace with zero login walls or telemetry opt-out dark patterns.
7. **Open-Source Dependencies:** Every library, runtime, and tool must carry an OSI-approved open-source license compatible with Apache-2.0 distribution.
8. **Cross-Platform Desktop Compatibility:** Native desktop feel (system tray, OS notifications, keyboard shortcuts, file drag-and-drop) across macOS, Windows, and Linux.

---

## 3. Target Personas

### 3.1 Privacy-Conscious Individual ("The Local-First Organizer")
- Wants a single desktop workspace for daily tasks, reminders, notes, and receipts/PDFs.
- Refuses to upload personal financial, medical, or family documents to cloud SaaS tools.
- Values fast keyboard-driven capture and reliable local backups.

### 3.2 Knowledge Worker / Developer ("The Deep-Focus Maker")
- Manages recurring commitments, multi-step projects, and reference notes alongside local PDFs/screenshots.
- Works offline frequently (travel, air-gapped networks) and wants instant full-text search across notes and OCR'd documents.
- Optionally runs local Ollama models (e.g., Llama, Qwen, Mistral) to summarize documents or extract action items from notes.

### 3.3 Everyday Commitment Tracker ("The Zero-Subscription Household User")
- Needs simple daily planning ("Today", "Upcoming", "Inbox"), recurring reminders (bills, appointments, habits), and quick document lookup without paying \$10–\$20/month.

---

## 4. Functional Requirements

### 4.1 Quick Capture & Inbox (Capture Module)
- **FR-CAP-01:** Global keyboard shortcut and in-app quick-capture bar to record a thought, task, note, or file in under 2 seconds.
- **FR-CAP-02:** Unprocessed items land in an **Inbox** queue where users can triage them into Tasks, Notes, or Projects, attach due dates, or archive them.
- **FR-CAP-03:** Support drag-and-drop or clipboard paste of text, images, and PDFs directly into Inbox or any item.

### 4.2 Commitments, Projects & Reminders (Commitments Module)
- **FR-COM-01:** Full CRUD for **Tasks** with title, markdown description, status (`TODO`, `IN_PROGRESS`, `DONE`, `CANCELLED`), priority (`LOW`, `MEDIUM`, `HIGH`, `URGENT`), start date, due date/time, and completion timestamp.
- **FR-COM-02:** **Projects / Areas** for grouping related tasks and notes, with color/icon metadata and archive support.
- **FR-COM-03:** **Subtasks / Checklists** nested under a parent task with progress rollup.
- **FR-COM-04:** **Recurrence Rules** using RFC 5545 `RRULE` syntax (daily, weekly, monthly, custom intervals) that generate the next occurrence upon completion or schedule tick.
- **FR-COM-05:** **Local Reminders & OS Notifications:** Trigger native desktop notifications via Tauri when reminder timestamps fire, with snooze (`10m`, `1h`, `tomorrow`) and mark-done actions.
- **FR-COM-06:** Core views: **Inbox**, **Today**, **Upcoming (7-day / Calendar)**, **Projects**, **Completed / Logbook**.

### 4.3 Notes, Tags & Unified Search (Knowledge Module)
- **FR-KNW-01:** Markdown-based **Notes** that can exist standalone or be linked to Tasks and Projects.
- **FR-KNW-02:** Flat and hierarchical **Tags** applicable across Tasks, Notes, and Documents.
- **FR-KNW-03:** **Instant Local Full-Text Search** powered by SQLite FTS5 across task titles/descriptions, note bodies, tags, and extracted document/OCR text, returning results in < 100 ms for 50,000 items.

### 4.4 Document Ingestion, PDF Extraction & Local OCR (Documents Module)
- **FR-DOC-01:** Attach PDFs, images (PNG, JPEG, WebP, TIFF), and plain-text/Markdown files to Tasks, Notes, or the Document Library.
- **FR-DOC-02:** Store files in a local **content-addressed vault** (SHA-256 deduplicated) outside the SQLite database to keep DB size compact and backups fast.
- **FR-DOC-03:** Automatic background text extraction from PDFs via **Apache PDFBox**.
- **FR-DOC-04:** Automatic or on-demand local OCR for scanned PDFs and images via **Tesseract OCR**, feeding extracted text into the FTS5 search index.
- **FR-DOC-05:** Graceful degradation if Tesseract is not installed on the host OS (clear status indicator, PDF text extraction still works, OCR queued/skippable).

### 4.5 Optional Local AI Assistance (AI Module)
- **FR-AI-01:** Disabled by default; enabled explicitly in Settings by pointing to a local Ollama endpoint (default `http://127.0.0.1:11434`).
- **FR-AI-02:** Model discovery from local Ollama instance (`GET /api/tags`) and health check.
- **FR-AI-03:** Opt-in actions:
  - Extract suggested tasks/due dates from a Note or OCR'd Document (always presented for user confirmation; never mutates data silently).
  - Summarize a long Note or Document.
  - Natural-language quick-capture parsing (fallback to deterministic rule-based parser when AI is disabled).
- **FR-AI-04:** Strict local-only guardrails: refuse non-loopback Ollama endpoints unless the user explicitly overrides a security warning for a self-hosted LAN instance.

### 4.6 Backup, Restore & Data Portability (Backup Module)
- **FR-BKP-01:** Automated scheduled local backups (daily/weekly configurable) plus one-click manual backup producing a self-contained, integrity-verified `.dayflow-backup.zip` (SQLite snapshot + vault files + SHA-256 manifest).
- **FR-BKP-02:** Guided in-app Restore flow with pre-restore safety snapshot and schema version validation.
- **FR-BKP-03:** Full workspace export to human-readable **Markdown + JSON** bundle.

---

## 5. Non-Functional Requirements

| Category | Requirement | Target |
| :--- | :--- | :--- |
| **Performance** | Cold start to interactive UI | < 3.0 seconds on mid-range laptop |
| **Performance** | Local API P95 latency (CRUD) | < 30 ms |
| **Performance** | FTS5 search latency (50k records) | < 100 ms |
| **Memory** | Idle RSS (Desktop + Backend combined) | < 350 MB (JVM tuned with `-Xmx256m` default) |
| **Reliability** | Zero data loss on abrupt OS shutdown | SQLite WAL mode + `PRAGMA synchronous = FULL` + atomic file writes |
| **Privacy** | Outbound network calls by default | **0 bytes** (strictly loopback-only unless user configures LAN Ollama) |
| **Accessibility** | Keyboard navigation & contrast | WCAG 2.1 AA compliance, full keyboard navigation |
| **Portability** | Data directory relocation | Configurable `DAYFLOW_DATA_DIR` |

---

## 6. Explicit Non-Goals (Out of Scope for v1)

To preserve architectural simplicity and zero recurring costs, the following are explicitly **out of scope**:
- Hosted cloud sync servers, multi-tenant user accounts, or real-time multi-user collaboration.
- Paid third-party AI providers (OpenAI, Anthropic, Google Cloud APIs) as dependencies or defaults.
- Embedded web browser, email client, or calendar server (CalDAV/iCalendar import/export may be considered in later phases, not a hosted server).
- Mobile apps (iOS/Android) in v1 — desktop-first architecture comes first.
- Microservices, message brokers (Kafka/RabbitMQ), or external database servers (PostgreSQL/Redis).

---

## 7. Success Metrics (Local, Non-Telemetry)

Because DayFlow Zero collects **zero telemetry**, product quality is measured via engineering benchmarks, automated test suites, and community feedback:
1. 100% of core user journeys pass in an air-gapped (network-disabled) test environment.
2. Zero paid or non-OSI dependencies in automated license checks.
3. Backup-and-restore round-trip achieves 100% bit-for-bit logical parity in automated integration tests.
4. Reproducible build from clean checkout on macOS, Windows, and Linux.
