# Contributing to DayFlow Zero

Thank you for your interest in contributing to **DayFlow Zero**! DayFlow Zero is an Apache-2.0 open-source, local-first, privacy-focused desktop productivity workspace.

## Core Principles (Non-Negotiable)

All contributions must preserve:
1. **100% Local-First & Offline-First:** Core functionality must work without an internet connection, cloud accounts, or remote databases.
2. **Zero Mandatory Costs:** Do not introduce paid APIs, subscriptions, or proprietary SDKs.
3. **Privacy by Default:** No telemetry, analytics beacons, or outbound network calls without explicit opt-in (e.g., local Ollama on `127.0.0.1`).
4. **OSI-Approved Open-Source Licenses:** New dependencies must be compatible with `Apache-2.0` (no GPL/AGPL-only or commercial/Oracle-licensed artifacts).
5. **Modular Monolith Boundaries:** Backend modules communicate through application services and events—never cross-module repository imports (enforced by ArchUnit).

## Development Setup

See [DEVELOPMENT.md](./DEVELOPMENT.md) for prerequisites (OpenJDK/Temurin 21, Maven 3.9+, Node 22+, pnpm 10+, Rust 1.80+) and local run commands.

## Pull Request Workflow

1. Fork the repository and create a feature or fix branch from `main`.
2. Follow Conventional Commits (`feat:`, `fix:`, `docs:`, `test:`, `chore:`).
3. Keep changes focused and modular. Never modify previously released Flyway migrations (`V1`–`V9`); add a new sequential migration instead.
4. Run all verification checks locally before opening a PR:
   - Backend: `cd apps/backend && mvn clean test`
   - Frontend: `cd apps/desktop && pnpm test && pnpm typecheck && pnpm build`
   - Desktop Rust: `cd apps/desktop/src-tauri && cargo check && cargo test`
5. Fill out the Pull Request template completely.

## Reporting Security Vulnerabilities

Please **do not** open a public issue for security vulnerabilities. Follow the private disclosure process in [SECURITY.md](./SECURITY.md).

## License

By contributing to DayFlow Zero, you agree that your contributions will be licensed under the [Apache License, Version 2.0](./LICENSE).
