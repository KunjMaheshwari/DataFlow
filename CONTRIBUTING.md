# Contributing to Kunj’s Productivity App

Thank you for considering contributing to **Kunj’s Productivity App** (`com.dayflow.zero`)! We welcome bug reports, documentation improvements, tests, and carefully scoped code contributions.

By participating in this project, you agree to abide by our [Code of Conduct](./CODE_OF_CONDUCT.md).

---

## Core Principles & Platform Scope (Non-Negotiable)

All contributions must preserve:
1. **100% Local-First & Offline-First:** Core functionality must work without an internet connection, cloud accounts, or remote databases.
2. **Zero Mandatory Costs:** Do not introduce paid APIs, subscriptions, or proprietary SDKs.
3. **Privacy & Security by Default:** Zero telemetry, loopback-only (`127.0.0.1`) backend communication with `STDIN`-delivered session tokens, least-privilege Tauri capabilities, and cryptographic signature verification for updates.
4. **macOS `v1.0.0` Scope:** `v1.0.0` targets **macOS Apple Silicon (ARM64, macOS 12.0+)** exclusively. Do not introduce cross-platform architectural changes or claim Windows/Linux/Intel Mac support unless maintainers explicitly approve a new platform target.
5. **Apache-2.0 License Compatibility:** Any new dependency must carry an OSI-approved license compatible with `Apache-2.0` (see [DEPENDENCY_LICENSES.md](./DEPENDENCY_LICENSES.md)).
6. **Modular Monolith Boundaries:** Backend modules communicate through application services and domain events — never cross-module repository imports (enforced by ArchUnit).

---

## Repository Setup & Prerequisites

See [DEVELOPMENT.md](./DEVELOPMENT.md) for full details. On **macOS Apple Silicon**:
- **Java 21 LTS JDK** (Eclipse Temurin 21 or Homebrew OpenJDK 21 with `jlink`)
- **Apache Maven 3.9+**, **Node.js 22 LTS+**, **pnpm 10+**, **Rust 1.80+** (`aarch64-apple-darwin`)
- Xcode Command Line Tools (`xcode-select --install`)

```bash
# Fork & clone your repository
git clone https://github.com/<your-username>/DataFlow.git
cd DataFlow

# Install frontend dependencies
cd apps/desktop && pnpm install --frozen-lockfile && cd ../..

# Stage backend JAR + minimal jlink Java 21 runtime (required before cargo/tauri commands)
./scripts/prepare-release-resources.sh
```

---

## Build & Test Commands

Run all relevant checks locally before opening a Pull Request:

```bash
# Backend (Java 21 + Spring Boot + 19 ArchUnit rules)
cd apps/backend && mvn clean package

# Frontend (Vitest + TypeScript + Vite production build + prod audit)
cd apps/desktop && pnpm test && pnpm typecheck && pnpm build && pnpm audit --prod

# Desktop Shell (Tauri 2 Rust)
cd apps/desktop/src-tauri && cargo check && cargo test
```

---

## Coding Conventions

- **Java (`apps/backend`):** Java 21 features (records, switch expressions), 4-space indentation, strict package boundaries (`domain` / `application` / `infrastructure` / `api`).
- **TypeScript & React (`apps/desktop`):** Strict TypeScript (`strict: true`), 2-space indentation, semantic CSS tokens (`var(--...)`) supporting both Light and Dark themes; never bypass `src/lib/api/client.ts` for backend calls.
- **Rust (`apps/desktop/src-tauri`):** Idiomatic Rust 2021, 4-space indentation, minimal least-privilege Tauri permissions.
- **SQL & Flyway:** Never modify released migrations (`V1`–`V9`); add a new sequential migration (`V10__...`) when schema changes are approved.

---

## Branch Naming & Commit Messages

- **Branches:** Use descriptive prefixes:
  - `fix/<short-description>` (e.g., `fix/collapsed-sidebar-tooltip`)
  - `feat/<short-description>` (e.g., `feat/markdown-export`)
  - `docs/<short-description>` (e.g., `docs/update-readme-screenshots`)
- **Commits:** Follow [Conventional Commits](https://www.conventionalcommits.org/):
  - `feat:`, `fix:`, `docs:`, `test:`, `refactor:`, `chore:`

---

## Pull Request Requirements

1. Keep pull requests focused on a single concern.
2. Include unit or integration tests for bug fixes and new behavior.
3. Verify all backend, frontend, and Rust checks pass with zero new vulnerabilities.
4. Never commit secrets, `.env` files, signing keys (`*.key`, `*.sig`), local SQLite databases, or personal machine paths.
5. Complete the [Pull Request Template](./.github/PULL_REQUEST_TEMPLATE.md).

---

## Documentation Contributions

Documentation fixes, clearer setup notes, and clean macOS screenshots (captured against a fresh temporary `DAYFLOW_DATA_DIR` with no personal data) are always appreciated. Keep documentation honest about what is implemented vs. planned.

---

## Reporting Bugs & Security Vulnerabilities

- **Bugs:** Use the [Bug Report template](./.github/ISSUE_TEMPLATE/bug_report.yml) and sanitize logs before attaching.
- **Security Vulnerabilities:** **Never** open a public GitHub issue for security bugs. Follow the private disclosure instructions in [SECURITY.md](./SECURITY.md).

---

## License

By contributing to Kunj’s Productivity App, you agree that your contributions will be licensed under the [Apache License, Version 2.0](./LICENSE).
