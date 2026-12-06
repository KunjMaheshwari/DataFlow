# DayFlow Zero

**DayFlow Zero** is a free, open-source, local-first desktop productivity platform that helps people capture, organize, remember, and complete everyday commitments — with zero mandatory recurring costs, zero cloud lock-in, and complete data ownership.

## Core Principles

1. **Zero mandatory recurring costs** — No paid APIs, subscriptions, hosted databases, or cloud storage required.
2. **Local-first data architecture** — All structured data lives in a local SQLite database; attachments live in a local content-addressed vault.
3. **Offline-first functionality** — 100% of core features work without an internet connection.
4. **Optional local AI** — Integrates with a local [Ollama](https://ollama.com/) runtime when installed and enabled; degrades gracefully when absent.
5. **Complete data ownership** — Standard SQLite, Markdown/JSON export, and deterministic backup/restore.
6. **No mandatory account registration** — Launch and use immediately.
7. **Open-source dependencies** — Every dependency is vetted for OSI-approved open-source licensing.
8. **Cross-platform desktop compatibility** — macOS, Windows, and Linux via Tauri 2 + Java 21.

## Repository Layout

```text
.
├── apps/
│   ├── desktop/              # Tauri 2 + React + TypeScript + Vite + Tailwind + shadcn/ui
│   └── backend/              # Java 21 + Spring Boot + Spring JDBC + SQLite + Flyway
├── packages/
│   └── contracts/            # Shared OpenAPI 3.1 contract definitions
├── docs/
│   └── adr/                  # Architecture Decision Records
├── scripts/                  # Local development and packaging helper scripts
├── PRD.md                    # Product Requirements Document
├── ARCHITECTURE.md           # System Architecture, Module Boundaries, Lifecycle, Backup
├── DATABASE_SCHEMA.md        # SQLite Schema, Indexes, FTS5, and Relationships
├── API_REFERENCE.md          # Local HTTP/JSON & Tauri IPC API Contracts
├── SECURITY.md               # Threat Model & Local Backend Communication Security
├── DEVELOPMENT.md            # Local Setup, Tooling, and Reproducible Workflows
├── ROADMAP.md                # Phased Delivery Roadmap
└── DEPENDENCY_LICENSES.md    # Dependency Audit, Licenses, and Technical Risks
```

## Documentation Index

| Document | Purpose |
| :--- | :--- |
| [PRD.md](./PRD.md) | Product vision, personas, functional & non-functional requirements, out-of-scope boundaries |
| [ARCHITECTURE.md](./ARCHITECTURE.md) | Modular monolith architecture, module boundaries, desktop lifecycle, backup & recovery |
| [DATABASE_SCHEMA.md](./DATABASE_SCHEMA.md) | Relational schema, ER diagram, FTS5 search indexes, Flyway migration conventions |
| [API_REFERENCE.md](./API_REFERENCE.md) | Localhost REST API contract, error envelopes, pagination, Tauri IPC bridge |
| [SECURITY.md](./SECURITY.md) | Local-only threat model, ephemeral port + per-launch bearer token, CSP, storage security |
| [DEVELOPMENT.md](./DEVELOPMENT.md) | Prerequisites, environment setup, running desktop & backend, testing |
| [ROADMAP.md](./ROADMAP.md) | Phase 0 through Phase 5 milestones and exit criteria |
| [DEPENDENCY_LICENSES.md](./DEPENDENCY_LICENSES.md) | Complete license inventory, compatibility analysis, and technical risk register |
| [docs/adr/](./docs/adr/README.md) | Architecture Decision Records (ADRs) |

## License

Licensed under the [Apache License, Version 2.0](./LICENSE).

## Implemented Capabilities (Phases 0–13)

- **Phases 0–4:** Local-first Tauri 2 + Java 21 Spring Boot + SQLite foundation, loopback `STDIN` token security, design system shell, and local profile/settings.
- **Phases 5–7:** Smart Inbox & Universal Capture (PDFBox/Tesseract), Tasks & Personal Commitments with timezone-aware recurrence, Unified Calendar & Intelligent Reminder Engine.
- **Phase 8:** Dashboard & Productivity Overview command center.
- **Phase 9:** Personal Admin & Financial Obligations (Overview, Bills & Payment History, Subscriptions with per-currency monthly/annual equivalents, Insurance, Warranties, and Expiring Documents) integrated with Commitments, Reminders, and Dashboard.
- **Phase 10:** Documents & Personal Knowledge Management (local vault library, folders, categories, tags, immutable version history, offline PDF/image/text previews, FTS5 search, cross-module links, and Storage Overview).
- **Phase 11:** Global Search & Intelligent Navigation (`⌘K` / `Ctrl+K` offline FTS5 search across all 11 entity types, composable filters, deterministic ranking, keyboard navigation, recent searches, and quick navigation).
- **Phase 12:** Intelligence, Search & Automation — Optional Local AI (`NoAiProvider` default + loopback-only `OllamaAiProvider`), Deterministic Productivity Analytics (Overview/Daily/Weekly/Monthly/Insights), and Local Workflow Automation (allowlisted rule engine, recursion/idempotency guards, approval gates, and execution history).
- **Phase 13:** Reliability, Security & Quality Engineering — Local Backup & Disaster Recovery (`VACUUM INTO` + Vault ZIP snapshots, SHA-256 manifests, ZIP-Slip protection, pre-restore snapshots & automatic rollback, retention policies), full security/dependency hardening, performance baseline & optimization, and end-to-end QA (`80` backend, `29` frontend, `7` Tauri tests).
