# ADR-0001: Monorepo Structure and Modular Monolith Backend

- **Status:** Accepted
- **Date:** 2026-12-05

## Context
DayFlow Zero is a local-first desktop application composed of a Tauri 2 / React desktop shell, a local Java 21 / Spring Boot backend, and shared API contracts. We need a repository and backend architecture that keeps development simple, enforces strong domain boundaries, avoids distributed-systems complexity, and minimizes runtime memory/CPU overhead on a user's personal computer.

## Decision
1. **Single Monorepo:** Organize the codebase into `apps/desktop`, `apps/backend`, `packages/contracts`, `docs/adr`, and `scripts`.
2. **Modular Monolith Backend:** Implement all backend domains (`capture`, `commitments`, `knowledge`, `documents`, `ai`, `backup`, `system`) inside a single Spring Boot JVM process with strict Java package boundaries enforced by ArchUnit tests.
3. **In-Process Events:** Use Spring's `ApplicationEventPublisher` for cross-module notifications instead of external message brokers.

## Alternatives Considered
- **Microservices:** Rejected. Running multiple local processes/brokers on a user's laptop wastes RAM, complicates desktop lifecycle supervision, and adds zero benefit for a single-user local app.
- **Multi-Repo Split:** Rejected. Synchronizing API contracts, OpenAPI specs, and desktop/backend releases across separate repos adds unnecessary friction.

## Consequences
- **Positive:** Single backend process to supervise, atomic SQLite transactions across related workflows, fast local refactoring, and low RAM footprint.
- **Negative:** Developers must respect package boundaries (mitigated via ArchUnit tests in CI).
