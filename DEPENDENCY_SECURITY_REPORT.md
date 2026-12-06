# DayFlow Zero — Dependency Security Report (Phase 13)

**Date:** 2026-12-06

## 1. Frontend (`apps/desktop` — pnpm)
- **Audit Command:** `cd apps/desktop && pnpm audit --prod`
- **Result:** **`No known vulnerabilities found`** (`0` Critical, `0` High, `0` Moderate, `0` Low).
- **Runtime Dependencies:** Minimal (`react`, `react-dom`, `lucide-react`, `@tauri-apps/api`, `clsx`, `tailwind-merge`). Zero external analytics, cloud SDKs, or telemetry packages.

## 2. Backend (`apps/backend` — Maven / Java 21)
- **Core Stack:** Spring Boot `3.4.3`, SQLite JDBC (`sqlite-jdbc`), Flyway Core, Apache PDFBox, Jackson, HikariCP, JUnit 5, ArchUnit.
- **License Compatibility:** Apache-2.0 / MIT / BSD compatible; zero copyleft/GPL runtime dependencies introduced in Phases 0–13.
- **Zero New External Dependencies Added in Phases 11–13:** Reused JDK 21 `java.net.http.HttpClient`, `java.util.zip`, `java.security.MessageDigest`, and Spring JDBC.

## 3. Desktop Shell (`apps/desktop/src-tauri` — Cargo / Rust)
- **Core Stack:** Tauri `2.x`, `serde`, `serde_json`, `reqwest` (loopback health checks), `rand`, `fs2` (single-instance lock).
- **Capabilities:** Minimal `core:default` only; no unnecessary native plugins.
