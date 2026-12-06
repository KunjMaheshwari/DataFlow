# Kunj’s Productivity App

**Kunj’s Productivity App** *(built on the DayFlow Zero open-source architecture, identifier `com.dayflow.zero`)* is a free, open-source (`Apache-2.0`), local-first **macOS desktop productivity application** that helps you capture, organize, remember, and complete everyday commitments — with **zero mandatory recurring costs**, **zero cloud lock-in**, **zero telemetry by default**, and **complete local data ownership**.

> **Supported Platform (`v1.0.0`):** **macOS (Apple Silicon / ARM64)** on macOS 12.0 or later. macOS is the only supported platform for this release. Intel Mac (`x86_64`), Windows, and Linux are not supported release targets in `v1.0.0`.

---

## Key Features

- **Dashboard & Productivity Overview:** Unified daily focus view combining tasks, commitments, calendar schedule, inbox queue, reminders, and personal obligations.
- **Smart Inbox & Universal Capture:** Rapid capture for notes, tasks, commitments, and files with built-in offline PDF text extraction (Apache PDFBox) and optional local OCR (Tesseract).
- **Tasks & Personal Commitments:** Full lifecycle management, priorities, tags, subtasks, and timezone-aware recurring schedules.
- **Calendar & Intelligent Reminder Engine:** Schedule views, due-item projections, snooze/dismiss workflows, and native desktop notifications.
- **Personal Admin & Financial Obligations:** Centralized tracker for bills & payment history, subscriptions (per-currency monthly/annual equivalents), insurance policies, warranties, and expiring documents.
- **Documents & Personal Knowledge Management:** Local content-addressed document vault with folders, categories, tags, immutable version history, offline PDF/image/text previews, and cross-module links.
- **Global Search & Intelligent Navigation (`⌘K` / `Ctrl+K`):** Sub-millisecond SQLite FTS5 search across 11 entity types with composable filters, keyboard navigation, and recent searches.
- **Optional Local AI (Disabled by Default):** Connects only to a user-installed loopback [Ollama](https://ollama.com/) instance (`127.0.0.1`) for read-only inbox triage, document summaries, natural-language parsing, and daily planning.
- **Productivity Analytics:** Deterministic, timezone-safe daily, weekly, and monthly productivity metrics computed directly from local SQLite data.
- **Local Workflow Automation:** Allowlisted trigger/condition/action engine with recursion guards, idempotency keys, approval gates, and audit history.
- **Backup & Disaster Recovery:** Consistent SQLite `VACUUM INTO` + vault ZIP snapshots with SHA-256 manifests, ZIP-Slip protection, automatic `PRE_RESTORE` snapshots, atomic rollback on failure, and retention policies.

---

## Architecture Overview

```text
┌────────────────────────────────────────────────────────────────────┐
│  Tauri 2 Native Desktop Shell (Rust + React 19 + TypeScript)       │
│  • Least-privilege capabilities (core:default) & strict CSP        │
│  • Single-instance OS lock & backend process supervisor/watchdog   │
│  • Generates 256-bit per-launch session token delivered via STDIN  │
└───────────────────────────────┬────────────────────────────────────┘
                                │ Loopback HTTP (127.0.0.1:<ephemeral>)
                                │ Header: X-DayFlow-Token
┌───────────────────────────────▼────────────────────────────────────┐
│  Bundled Minimal Java 21 Runtime (jlink) + Spring Boot Backend     │
│  • Modular monolith enforced by ArchUnit (19 boundary rules)       │
│  • SQLite 3 (WAL, foreign_keys=ON, FTS5) + Flyway migrations V1–V9 │
│  • Local OS AppData directory: db/, vault/, backups/, logs/        │
└────────────────────────────────────────────────────────────────────┘
```

### Data Ownership & Safe Upgrades / Uninstalls
- All user data is stored locally in `~/Library/Application Support/com.dayflow.zero` (overridable via `DAYFLOW_DATA_DIR`), containing `db/dayflow.db`, `vault/`, `backups/`, and `logs/`.
- **Upgrading or removing the `.app` bundle never deletes your user data.** Flyway automatically applies forward-only schema migrations on upgrade while preserving existing records.

---

## Installation & Building from Source (macOS Apple Silicon)

End users installing the packaged `.dmg` **do not need to install Java** — `Kunj’s Productivity App.app` embeds a minimal `jlink` Java 21 runtime alongside the backend JAR.

### Installing from the `.dmg`
1. Open `Kunj’s Productivity App_1.0.0_aarch64.dmg`.
2. Drag **Kunj’s Productivity App** to `/Applications`.
3. Launch the app. *(For local unsigned builds, right-click the app and choose **Open** on first launch.)*

### Prerequisites (Building from Source on macOS Apple Silicon)
- **macOS 12.0+ (Apple Silicon / ARM64)** with Xcode Command Line Tools (`xcode-select --install`)
- **Java 21 LTS JDK** (Eclipse Temurin / OpenJDK 21 with `jlink`)
- **Apache Maven 3.9+**, **Node.js 22+**, **pnpm 10+**, **Rust 1.80+** (`rustup`, `aarch64-apple-darwin`)
- See [DEVELOPMENT.md](./DEVELOPMENT.md) for local dev commands.

### Production macOS Build
```bash
# 1. Build backend JAR and stage minimal jlink Java 21 runtime
./scripts/prepare-release-resources.sh

# 2. Install frontend dependencies and build native macOS .app and .dmg
cd apps/desktop
pnpm install --frozen-lockfile
pnpm tauri build
```
Built artifacts are written to `apps/desktop/src-tauri/target/release/bundle/`:
- `macos/Kunj’s Productivity App.app`
- `dmg/Kunj’s Productivity App_1.0.0_aarch64.dmg`

---

## Documentation Index

| Document | Purpose |
| :--- | :--- |
| [ARCHITECTURE.md](./ARCHITECTURE.md) | Modular monolith architecture, module boundaries, lifecycle, backup & recovery |
| [DATABASE_SCHEMA.md](./DATABASE_SCHEMA.md) | SQLite schema, ER diagram, FTS5 indexes, Flyway migrations |
| [API_REFERENCE.md](./API_REFERENCE.md) | Localhost REST API contract & Tauri IPC bridge |
| [SECURITY.md](./SECURITY.md) | Local threat model, session-token security, vulnerability disclosure |
| [DEVELOPMENT.md](./DEVELOPMENT.md) | Local development setup, testing, and environment variables |
| [CONTRIBUTING.md](./CONTRIBUTING.md) | Contribution guidelines and pull-request checklist |
| [CHANGELOG.md](./CHANGELOG.md) | Version history and release notes |
| [DEPENDENCY_LICENSES.md](./DEPENDENCY_LICENSES.md) | Open-source license inventory and compatibility audit |
| [NOTICE](./NOTICE) | Apache-2.0 third-party attribution notices |

---

## License

Licensed under the [Apache License, Version 2.0](./LICENSE). See [NOTICE](./NOTICE) for third-party attributions.
