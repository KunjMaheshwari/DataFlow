<p align="center">
  <img src="./appIcon.png" alt="Kunj’s Productivity App Icon" width="96" height="96" />
</p>

<h1 align="center">Kunj’s Productivity App</h1>

<p align="center">
  <strong>Your life, organized. Your data, yours. Forever free.</strong>
</p>

<p align="center">
  <a href="./LICENSE"><img alt="License: Apache-2.0" src="https://img.shields.io/badge/License-Apache--2.0-blue.svg" /></a>
  <img alt="Platform: macOS Apple Silicon" src="https://img.shields.io/badge/Platform-macOS%20Apple%20Silicon%20(ARM64)-black.svg" />
  <img alt="Version: 1.0.0" src="https://img.shields.io/badge/Version-1.0.0-brightgreen.svg" />
  <img alt="Local-First: 100% Offline" src="https://img.shields.io/badge/Architecture-100%25%20Local--First-0f766e.svg" />
</p>

---

**Kunj’s Productivity App** *(built on the DayFlow Zero open-source architecture, bundle identifier `com.dayflow.zero`)* is a free, open-source, **local-first desktop productivity workspace** for macOS. It brings together tasks, personal commitments, calendar scheduling, reminders, personal admin obligations, document management, global search, productivity analytics, local workflow automation, optional local AI, and verified backups inside a single offline-first application.

### Local-First Philosophy
- **Complete Data Ownership:** Your structured data lives in a standard local SQLite database and your files live in a local content-addressed vault on your Mac.
- **100% Offline-First:** Every core workflow operates without an internet connection, cloud account, or remote server.
- **Zero Mandatory Costs:** No paid APIs, subscriptions, or proprietary cloud backends are required.
- **Privacy by Default:** Zero telemetry, zero analytics beacons, and strictly loopback-only (`127.0.0.1`) internal communication.

> **Platform Scope (`v1.0.0`):** `v1.0.0` targets **macOS Apple Silicon (ARM64)** on macOS 12.0 or later exclusively. Intel Mac (`x86_64`), Windows, and Linux are **not supported release targets** in `v1.0.0`.

---

## Screenshots

The following screenshots were captured directly from the native macOS Apple Silicon Tauri application (`v1.0.0` dark theme):

| Home Dashboard (Expanded Sidebar) | Collapsed Icon Sidebar |
| :---: | :---: |
| ![Home Dashboard](./audit-artifacts/ui-updater-audit/01_expanded_sidebar.png) | ![Collapsed Sidebar](./audit-artifacts/ui-updater-audit/02_collapsed_sidebar.png) |

| Settings — Productivity Defaults | Settings — About & Updater Status |
| :---: | :---: |
| ![Settings Productivity](./audit-artifacts/ui-updater-audit/08_settings_productivity.png) | ![Settings About and Updater](./audit-artifacts/ui-updater-audit/09_settings_about_updater.png) |

> **Contributing Screenshots:** These captures show the Dashboard, Sidebar, and Settings views and do not cover every module (such as Smart Inbox, Calendar, Personal Admin, Documents, Analytics, or Automations). Contributors are welcome to submit additional clean macOS screenshots (captured against a fresh test database with no personal data) via Pull Request.

---

## Features

All capabilities below are implemented and verified in `v1.0.0`:

- **Dashboard & Productivity Overview:** Unified daily focus workspace aggregating today’s tasks, upcoming commitments, 7-day schedule, overdue items, inbox triage count, and active reminders.
- **Smart Inbox & Universal Capture:** Fast capture (`⌘J`) for notes, tasks, commitments, and files with offline PDF text extraction (Apache PDFBox) and optional local OCR (Tesseract).
- **Tasks & Personal Commitments:** Full lifecycle management, subtasks, dependencies, priorities, categories, tags, and timezone-aware recurrence rules.
- **Calendar & Intelligent Reminders:** Day/week/month scheduling, due-item projection, snooze/dismiss workflows, quiet hours, and native macOS desktop notifications.
- **Personal Admin & Financial Obligations:** Centralized tracker for bills & payment history, subscriptions (per-currency monthly/annual rollups), insurance policies, warranties, and expiring documents.
- **Documents & Personal Knowledge Management:** Local content-addressed document vault with folders, categories, tags, immutable version history, offline PDF/image/text previews, and cross-module entity links.
- **Global Search & Intelligent Navigation (`⌘K`):** Sub-millisecond SQLite FTS5 search across 11 entity types with composable filters, deterministic ranking, keyboard navigation, and recent searches.
- **Optional Local AI (Disabled by Default):** Connects strictly to a user-installed loopback [Ollama](https://ollama.com/) instance (`127.0.0.1`) for read-only inbox triage, document summaries, natural-language task parsing, and daily planning suggestions. Degrades cleanly when disabled or absent.
- **Productivity Analytics:** Deterministic, timezone-safe SQLite aggregations for daily, weekly, and monthly completion trends and insights.
- **Local Workflow Automation:** Allowlisted trigger/condition/action rule engine with recursion guards, persisted idempotency keys, approval gates, and execution history.
- **Backup & Disaster Recovery:** Consistent SQLite `VACUUM INTO` + vault ZIP snapshots with SHA-256 `manifest.json`, ZIP-Slip/symlink rejection, automatic `PRE_RESTORE` recovery snapshots, atomic rollback on failure, FTS5 rebuild, scheduled backups, and retention cleanup.
- **Privacy & Security:** Loopback-only (`127.0.0.1`) ephemeral port binding, per-launch 256-bit `STDIN`-delivered session token (`X-DayFlow-Token`), strict CSP, and least-privilege Tauri capabilities.

> **Updater Status Note:** The Tauri 2 automatic updater UI (**Settings → About → Update Application**) and cryptographic signature verification architecture are implemented in code, but **live signed update distribution is not yet active** until a repository signing key and signed GitHub Releases are published. Local builds honestly display an **Updates Unavailable** state. See [docs/release/AUTO_UPDATER_AND_SIGNING.md](./docs/release/AUTO_UPDATER_AND_SIGNING.md).

---

## Technology Stack

| Layer | Technology & Verified Version | Role |
| :--- | :--- | :--- |
| **Desktop Shell** | **Tauri 2** (`tauri` `2.x`, `@tauri-apps/api` `^2.3.0`, Rust) | Native macOS WebView shell, single-instance lock, backend process supervision |
| **Frontend** | **React 19** (`^19.0.0`), **TypeScript** (`^5.8.2`) | Strictly typed desktop UI |
| **Styling & Build** | **Vite** (`^6.2.0`), **Tailwind CSS 4** (`^4.0.9`), **Lucide React** | Fast bundling, semantic Light/Dark design tokens |
| **Local Backend** | **Java 21 LTS**, **Spring Boot `3.5.16`**, **Spring JDBC** | Modular monolith enforced by 19 ArchUnit boundary rules |
| **Database** | **SQLite 3** (`sqlite-jdbc` `3.49.1.0`, WAL + FTS5) | Embedded transactional persistence and full-text search |
| **Migrations** | **Flyway Community** (`V1`–`V9`) | Forward-only schema evolution |
| **Document Parsing** | **Apache PDFBox `3.0.8`** + optional **Tesseract OCR** | Offline PDF text extraction and optional local OCR |
| **Optional Local AI** | **Ollama** (user-installed, `127.0.0.1` loopback only) | 100% opt-in local LLM assistance (disabled by default) |

---

## Architecture

```mermaid
flowchart TB
    subgraph Shell["Tauri 2 Native Desktop Shell (macOS ARM64)"]
        UI["React 19 + TypeScript UI\n(Strict CSP, Core Capabilities)"]
        Sup["Rust Supervisor & Watchdog\n(Single-Instance Lock, STDIN Token)"]
    end

    subgraph Backend["Bundled jlink Java 21 + Spring Boot 3.5.16"]
        Sec["LocalSecurityFilter\n(127.0.0.1, Host/Origin, X-DayFlow-Token)"]
        Mod["Modular Monolith Services\n(Inbox, Tasks, Calendar, Admin, Docs,\nSearch, Analytics, Automation, Backup, AI)"]
    end

    subgraph Storage["Local User Data (~/Library/Application Support/com.dayflow.zero)"]
        DB[("SQLite 3 (WAL + FTS5)\ndb/dayflow.db")]
        Vault["Content-Addressed Vault\nvault/"]
        Backups["Verified ZIP Backups\nbackups/"]
    end

    Ollama["Optional Local Ollama\n(127.0.0.1:11434, Disabled by Default)"]

    UI -->|"Loopback HTTP + X-DayFlow-Token"| Sec
    Sup -->|"Spawns & Monitors (STDIN EOF / PID)"| Backend
    Sec --> Mod
    Mod --> DB
    Mod --> Vault
    Mod --> Backups
    Mod -.->|"Opt-in Read-Only Loopback"| Ollama
```

- **Local-First Backend Lifecycle:** On launch, the Tauri Rust host acquires a single-instance OS lock (`dayflow.lock`), generates a cryptographically random 256-bit session token, spawns the bundled `jlink` Java 21 runtime + Spring Boot JAR, delivers the token exclusively over `STDIN`, waits for the authenticated loopback `READY` signal, and supervises health with automatic crash recovery and graceful shutdown (zero orphan Java processes).
- **Modular Monolith Boundaries:** Backend modules (`system`, `inbox`, `tasks`, `commitments`, `calendar`, `reminders`, `dashboard`, `personaladmin`, `documents`, `search`, `ai`, `automation`, `backup`) communicate through application services and domain events; cross-module repository imports are blocked at test time by ArchUnit.
- **Backup & Recovery:** Uses SQLite `VACUUM INTO` for transactionally consistent snapshots, packages `db/dayflow.db` + `vault/` into an atomic ZIP with SHA-256 `manifest.json`, validates checksums/FKs/integrity before restoring, saves an automatic `PRE_RESTORE` snapshot, and performs POSIX-atomic swaps with automatic rollback on failure.

---

## Privacy and Security

- **Local Storage Only:** All databases, documents, logs, and backups stay on your Mac under `~/Library/Application Support/com.dayflow.zero`.
- **No Mandatory Accounts or Paid APIs:** Launch and use immediately without signing up for any service.
- **Zero Telemetry by Default:** The application sends no usage analytics, crash telemetry, or tracking pings.
- **Optional Local AI:** Disabled by default (`NoAiProvider`); when explicitly enabled, only loopback URLs (`127.0.0.1` / `localhost`) are accepted to prevent SSRF, and sensitive identifiers are never sent.
- **Data Ownership & Portability:** Standard SQLite schema + deterministic ZIP backups you can export and verify anytime.

For full threat-model details and vulnerability disclosure instructions, see [SECURITY.md](./SECURITY.md).

---

## System Requirements

- **Operating System:** macOS **12.0 (Monterey)** or later
- **Architecture:** **Apple Silicon (ARM64 / M-series)**
- **Java Runtime:** **Not required for end users** — packaged macOS `.app`/`.dmg` bundles embed a minimal `jlink` Java 21 runtime.

> **Unsupported Platforms (`v1.0.0`):** Intel Mac (`x86_64`), Windows, and Linux are not supported release targets in `v1.0.0`.

---

## Installation (macOS Apple Silicon)

> **Availability Note:** Public GitHub Releases have not been published yet. Once `v1.0.0` is published on GitHub Releases (`https://github.com/KunjMaheshwari/DataFlow/releases`), users will be able to download the official `.dmg` directly. Until then, you can build the `.dmg` locally using the [Development Setup](#development-setup) instructions below.

### Installing from the `.dmg` (Once Published or Built Locally)
1. **Verify the Download:** Compare the SHA-256 checksum of `Kunj’s Productivity App_1.0.0_aarch64.dmg` against the checksum published with the release:
   ```bash
   shasum -a 256 "Kunj’s Productivity App_1.0.0_aarch64.dmg"
   ```
2. **Install:** Open the `.dmg` and drag **Kunj’s Productivity App** into `/Applications`.
3. **Launch:** Open **Kunj’s Productivity App** from Applications. *(For locally built unsigned `.app` bundles, right-click the app and select **Open** on first launch.)*
4. **Uninstall:** Drag **Kunj’s Productivity App** from `/Applications` to the Trash. **Uninstalling the app binary never deletes your user data.**

### Locating Your Data & Backups
- **Default Data Directory:** `~/Library/Application Support/com.dayflow.zero` *(overridable via `DAYFLOW_DATA_DIR`)*
  - `db/dayflow.db` — SQLite 3 database
  - `vault/` — Content-addressed document files
  - `backups/` — Local verified backup ZIP archives
  - `logs/` — Local diagnostic logs

---

## Development Setup

### Prerequisites (macOS Apple Silicon)
Developers building from source **do** need a local **Java 21 JDK** (with `jlink`) so the build script can compile the backend and assemble the bundled minimal runtime for end users:

- **macOS 12.0+ (Apple Silicon / ARM64)** + Xcode Command Line Tools (`xcode-select --install`)
- **Java 21 LTS JDK** (Eclipse Temurin 21 or Homebrew OpenJDK 21 with `jlink`)
- **Apache Maven 3.9+**, **Node.js 22 LTS+**, **pnpm 10+**, **Rust 1.80+** (`rustup` targeting `aarch64-apple-darwin`)
- *(Optional)* **Tesseract OCR** (`brew install tesseract`) and **Ollama**

### Commands

```bash
# 1. Install frontend dependencies
cd apps/desktop
pnpm install --frozen-lockfile
cd ../..

# 2. Run backend tests & package Spring Boot JAR
cd apps/backend
mvn clean package
cd ../..

# 3. Stage the backend JAR + minimal jlink Java 21 runtime (~47 MB)
./scripts/prepare-release-resources.sh

# 4. Run frontend unit/UI tests, typecheck, and production build
cd apps/desktop
pnpm test
pnpm typecheck
pnpm build

# 5. Run Tauri Rust checks and tests
cd src-tauri
cargo check
cargo test
cd ..

# 6. Start interactive desktop development mode (Vite HMR + native Tauri window)
pnpm tauri dev

# 7. Build production macOS Apple Silicon .app and .dmg
pnpm tauri build
```

Built production bundles are written to `apps/desktop/src-tauri/target/release/bundle/`:
- `macos/Kunj’s Productivity App.app`
- `dmg/Kunj’s Productivity App_1.0.0_aarch64.dmg`

For detailed environment variables and troubleshooting, see [DEVELOPMENT.md](./DEVELOPMENT.md).

---

## Project Structure

```text
.
├── appIcon.png                     # Official application source icon (1254×1254 PNG)
├── apps/
│   ├── backend/                    # Java 21 + Spring Boot 3.5.16 modular monolith + Flyway V1–V9
│   └── desktop/
│       ├── src/                    # React 19 + TypeScript + Tailwind CSS 4 UI
│       ├── public/                 # Static UI assets (app-icon.png)
│       └── src-tauri/              # Tauri 2 Rust host (supervisor, lock, notifications, updater)
├── packages/
│   └── contracts/                  # Shared OpenAPI 3.1 API specification (openapi.yaml)
├── scripts/                        # Environment check & jlink release resource staging scripts
├── docs/                           # Architecture Decision Records (ADRs), module & updater guides
├── .github/                        # Issue templates, PR template, signed macOS release workflow
├── ARCHITECTURE.md                 # System architecture, module boundaries & lifecycle
├── DATABASE_SCHEMA.md              # SQLite schema, FTS5 indexes & Flyway conventions
├── API_REFERENCE.md                # Localhost REST API contract & Tauri IPC bridge
├── SECURITY.md                     # Threat model & vulnerability disclosure policy
├── DEVELOPMENT.md                  # Local developer setup & environment variables
├── CONTRIBUTING.md                 # Contribution guidelines & PR checklist
├── CODE_OF_CONDUCT.md              # Contributor Covenant Code of Conduct
├── CHANGELOG.md                    # Release history
├── DEPENDENCY_LICENSES.md          # Open-source license inventory & compatibility audit
├── LICENSE                         # Apache License, Version 2.0
└── NOTICE                          # Third-party attribution notices
```

---

## Testing

Latest verified test results on macOS Apple Silicon (`aarch64-apple-darwin`, OpenJDK `21.0.10`, Rust `1.98.0`):

| Suite | Command | Verified Result |
| :--- | :--- | :--- |
| **Backend** | `cd apps/backend && mvn clean package` | **81/81 tests PASS** (`19/19` ArchUnit module boundary rules) |
| **Frontend** | `cd apps/desktop && pnpm test` | **15/15 files, 36/36 tests PASS** |
| **TypeScript & Build** | `cd apps/desktop && pnpm typecheck && pnpm build` | **0 TS errors**, clean Vite production build |
| **Frontend Prod Audit** | `cd apps/desktop && pnpm audit --prod` | **0 known vulnerabilities** |
| **Tauri Rust** | `cd apps/desktop/src-tauri && cargo check && cargo test` | **10/10 tests PASS** (supervisor crash recovery, lock, notifications, updater config) |
| **Packaged macOS Smoke** | Clean-env launch without system Java (`env -i PATH="/usr/bin:/bin"`) | **PASS** — `V1`–`V9` migrations, `PRAGMA integrity_check=ok`, `0` FK violations, `0` orphan Java PIDs |

---

## Roadmap (Future Ideas — Not Yet Implemented)

The following items are **future opportunities** beyond `v1.0.0`:
- Apple Developer ID code signing, notarization, and live signed GitHub Releases for automatic updates (`latest.json` workflow automation).
- Optional Markdown / JSON full-workspace export & import alongside ZIP backups.
- Potential future evaluation of Intel macOS (`x86_64`), Linux, or Windows targets if cross-platform CI runners and native QA are established.
- Future Spring Boot 4.x / Spring Framework 7.x major upgrade once ecosystem dependencies stabilize.

---

## Contributing

Contributions are welcome! Please read [CONTRIBUTING.md](./CONTRIBUTING.md) and our [Code of Conduct](./CODE_OF_CONDUCT.md) before opening an issue or pull request.

---

## License

Licensed under the [Apache License, Version 2.0](./LICENSE). See [NOTICE](./NOTICE) and [DEPENDENCY_LICENSES.md](./DEPENDENCY_LICENSES.md) for third-party component licenses and attributions (including the bundled Eclipse Temurin / OpenJDK 21 runtime under GPLv2 with Classpath Exception).

---

## Acknowledgements

Kunj’s Productivity App builds on the work of the open-source communities behind [Tauri](https://tauri.app/), [React](https://react.dev/), [Vite](https://vite.dev/), [Tailwind CSS](https://tailwindcss.com/), [Lucide](https://lucide.dev/), [Spring Boot](https://spring.io/projects/spring-boot), [SQLite](https://sqlite.org/), [Flyway](https://www.red-gate.com/products/flyway/), [Apache PDFBox](https://pdfbox.apache.org/), [OpenJDK / Eclipse Temurin](https://adoptium.net/), [Tesseract OCR](https://github.com/tesseract-ocr/tesseract), and [Ollama](https://ollama.com/). Mention of these projects does not imply endorsement.

---

## Support

- **Bug Reports:** Open a [Bug Report](https://github.com/KunjMaheshwari/DataFlow/issues/new?template=bug_report.yml) on GitHub (please remove personal data, tokens, and local paths from logs).
- **Feature Requests:** Open a [Feature Request](https://github.com/KunjMaheshwari/DataFlow/issues/new?template=feature_request.yml) on GitHub.
- **Security Vulnerabilities:** Do **not** open a public issue — follow the private reporting instructions in [SECURITY.md](./SECURITY.md).
