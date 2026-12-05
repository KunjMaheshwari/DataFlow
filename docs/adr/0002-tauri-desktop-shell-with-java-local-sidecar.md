# ADR-0002: Tauri 2 Desktop Shell with Supervised Java 21 Backend Sidecar

- **Status:** Accepted
- **Date:** 2026-12-05

## Context
DayFlow Zero requires a cross-platform desktop UI (macOS, Windows, Linux) with native OS integrations (notifications, system tray, global shortcuts, file dialogs) alongside a mature backend ecosystem for PDF extraction (Apache PDFBox), scheduling, SQLite/Flyway migrations, and clean modular architecture.

## Decision
1. Use **Tauri 2** (Rust native host + OS WebView) hosting a **React + TypeScript + Vite + Tailwind CSS + shadcn/ui** frontend.
2. Run the **Java 21 + Spring Boot** backend as a local child process supervised by the Tauri Rust host (lifecycle management, ephemeral port discovery, health watchdog, graceful shutdown, and orphan-process protection).
3. Bundle a `jlink`-trimmed **Eclipse Temurin 21** runtime in release installers so end users require zero manual runtime installation.

## Alternatives Considered
- **Electron:** Rejected due to higher idle RAM footprint and Chromium bundle size compared to Tauri 2's OS WebView.
- **All-Rust Backend inside Tauri:** Rejected because the target stack specifies Java 21 + Spring Boot + Apache PDFBox + Flyway, which provide mature, battle-tested document processing and enterprise-grade maintainability.

## Consequences
- **Positive:** Small WebView memory footprint, native OS integrations, strong Java ecosystem for PDF/scheduling/JDBC, and clean separation between UI and domain engine.
- **Negative:** Requires careful process-supervision engineering (startup handshake, crash restart, orphan cleanup) and `jlink` packaging in Phase 5.
