# Changelog

All notable changes to **Kunj’s Productivity App** *(formerly DayFlow Zero; bundle ID `com.dayflow.zero` preserved)* are documented in this file.
This project adheres to [Semantic Versioning](https://semver.org/).

## [1.0.0] — 2026-12-06 (Initial macOS Apple Silicon Release)

### Supported Platform
- **macOS (Apple Silicon / ARM64)** on macOS 12.0+. macOS is the only supported platform for `v1.0.0` (Intel Mac, Windows, and Linux are not supported release targets).

### Highlights
- **100% Local-First Desktop Architecture:** Tauri 2 native desktop shell supervising an embedded Java 21 Spring Boot modular monolith with SQLite (WAL mode + FTS5) and a local content-addressed document vault.
- **Self-Contained Runtime:** Bundles a minimal `jlink` Java 21 runtime and backend JAR—end users do not need to install Java separately.
- **Zero-Trust Loopback Security:** Binds strictly to `127.0.0.1` on an ephemeral port with a per-launch 256-bit `STDIN`-delivered `X-DayFlow-Token`, strict CSP, least-privilege Tauri `core:default` capabilities, and automatic parent-process watchdog + graceful shutdown (zero orphan Java processes).

### Core Modules Included
- **Dashboard & Productivity Overview:** Unified daily focus command center aggregating tasks, commitments, schedule, inbox, reminders, and personal admin obligations.
- **Smart Inbox & Universal Capture:** Fast capture for notes, tasks, commitments, and document files with offline PDFBox text extraction and optional local Tesseract OCR.
- **Tasks & Personal Commitments:** Full lifecycle management, subtasks, priorities, tags, and timezone-aware recurrence rules.
- **Calendar & Intelligent Reminder Engine:** Day/week/month schedule, due-item projection, snooze/dismiss workflows, and native desktop notifications.
- **Personal Admin & Financial Obligations:** Centralized tracker for bills & payment history, subscriptions (per-currency monthly/annual rollups), insurance policies, warranties, and expiring documents.
- **Documents & Personal Knowledge Management:** Local document vault with folders, categories, tags, immutable version history, offline PDF/image/text previews, and cross-module links.
- **Global Search & Intelligent Navigation (`⌘K` / `Ctrl+K`):** Sub-millisecond SQLite FTS5 search across 11 entity types with composable filters, deterministic ranking, keyboard navigation, and recent searches.
- **Optional Local AI:** Disabled by default (`NoAiProvider`); optional loopback-only Ollama integration (`127.0.0.1`) for read-only inbox triage, document summaries, natural-language task parsing, and daily planning.
- **Productivity Analytics:** Deterministic, timezone-safe SQLite aggregations for daily, weekly, and monthly productivity trends and insights.
- **Local Workflow Automation:** Allowlisted trigger/condition/action engine with recursion guards, persisted idempotency keys, approval gates, and execution history.
- **Backup & Disaster Recovery:** Consistent SQLite `VACUUM INTO` + vault ZIP snapshots with SHA-256 `manifest.json`, ZIP-Slip/symlink rejection, `PRE_RESTORE` snapshots, atomic rollback on failure, FTS5 rebuild, scheduled backups, and retention cleanup.

### Branding
- Official display name set to **Kunj’s Productivity App** with custom application icon generated from `appIcon.png` for the macOS `.app` and `.dmg` bundles (preserving bundle identifier `com.dayflow.zero`, SQLite schema/migrations, and user data directories).

### Security & Dependency Hardening
- Upgraded Spring Boot to `3.5.16` (Tomcat `10.1.62`, Jackson `2.18.11`, Log4j API `2.25.5`, PDFBox `3.0.8`), resolving 78 Maven transitive advisories.
- Zero reachable vulnerabilities across Maven, Cargo (`405` crates), and npm production dependencies (`pnpm audit --prod`).
- User data (`db/`, `vault/`, `backups/`) is stored in the OS application data directory and is preserved across application upgrades and uninstalls.
