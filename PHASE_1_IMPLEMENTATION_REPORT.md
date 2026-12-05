# Phase 1 Implementation Report — Core Runtime, Security & Lifecycle Spine

- **Phase:** Phase 1 — Core Runtime, Security & Lifecycle Spine
- **Status:** Complete & Verified (Ready for Approval)
- **Date:** 2026-12-05

---

## 1. Summary of Implemented Components

Phase 1 delivers the complete end-to-end local desktop runtime spine without prematurely implementing product CRUD features:

1. **Backend Bootstrap & Database Hardening (`apps/backend`)**
   - Automatic `DAYFLOW_DATA_DIR/{db,vault,backups,logs}` creation with `0700` (`rwx------`) POSIX permissions before HikariCP/SQLite initialization (`DataDirectoryEnvironmentPostProcessor` + `JdbcConfiguration` `BeanFactoryPostProcessor`).
   - SQLite-aware `SqliteExceptionTranslator` mapping SQLite constraint (`19`) and lock (`5`/`6`) errors to standard Spring DAO exceptions (`DataIntegrityViolationException`, `DuplicateKeyException`, `CannotAcquireLockException`).
   - Global RFC 9457 (`application/problem+json`) error handling (`GlobalExceptionHandler` + `ApiError` + `ApiException`).
   - Structured stdout readiness announcement (`ReadinessAnnouncer` emitting `{"event":"READY","port":<port>,"pid":<pid>,"version":"0.1.0"}` without ever logging the session token).
   - Parent-process death detection (`ParentProcessWatchdog` monitoring stdin EOF + `--dayflow.lifecycle.parent-pid`) and idempotent graceful shutdown (`ShutdownService` running `PRAGMA wal_checkpoint(TRUNCATE)` before closing the Spring context).

2. **Localhost Security Spine (`com.dayflow.zero.security`)**
   - Loopback-only binding (`server.address=127.0.0.1`, `server.port=0`).
   - `SessionTokenHolder`: reads 256-bit session token via single-line stdin handshake in production (`TokenSource.STDIN`), fails closed if absent or `< 32` chars, validates via constant-time `MessageDigest.isEqual`, and never logs or serializes the token.
   - `LocalSecurityFilter` (`Ordered.HIGHEST_PRECEDENCE`):
     - Rejects non-loopback `remoteAddr` (`403`).
     - Enforces strict `Host` header matching `127.0.0.1:<bound-port>` / `[::1]:<bound-port>` (anti-DNS-rebinding, `403`).
     - Validates `Origin` strictly against platform-aware Tauri WebView origins (`tauri://localhost`, `http://tauri.localhost`, `https://tauri.localhost`) plus dev origins (`http://127.0.0.1:5173`, `http://localhost:5173`) ONLY when `dayflow.security.allow-dev-origins=true`. Never uses wildcard `*` CORS.
     - Handles `OPTIONS` CORS preflight explicitly (`204 No Content`, echoing exact allowed `Origin`, `Vary: Origin`, `Access-Control-Allow-Headers: Content-Type, Accept, X-DayFlow-Token`).
     - Rejects tokens in URL query parameters (`401`).
     - Enforces `X-DayFlow-Token` on all `/api/v1/**` requests (`401`), emits `Cache-Control: no-store` and `X-Content-Type-Options: nosniff`, and sets zero cookies.

3. **System API Endpoints (`com.dayflow.zero.system`)**
   - `GET /api/v1/system/health`
   - `GET /api/v1/system/diagnostics`
   - `GET /api/v1/system/settings`
   - `PATCH /api/v1/system/settings`
   - `POST /api/v1/system/shutdown`
   - Updated [packages/contracts/openapi.yaml](./packages/contracts/openapi.yaml) to keep the OpenAPI 3.1 contract in sync with `settings`.

4. **Tauri 2 Rust Backend Supervisor (`apps/desktop/src-tauri`)**
   - `lock.rs` (`SingleInstanceLock`): Cross-platform advisory file lock (`DAYFLOW_DATA_DIR/dayflow.lock`) using Rust std `File::try_lock()` with `0700` dir permissions.
   - `http_client.rs`: Zero-dependency loopback HTTP/1.1 client for health verification and graceful shutdown requests.
   - `supervisor.rs` (`BackendSupervisor`):
     - Generates 256-bit CSPRNG token via `getrandom`.
     - Resolves Java 21 binary (bundled `jlink` JRE in release → `JAVA_HOME` → Homebrew `openjdk@21` → `java`) and backend JAR.
     - Spawns Java backend, delivers token via stdin, and keeps `ChildStdin` open for the backend's entire lifetime so OS pipe closure signals parent death.
     - Parses structured `READY` JSON line and verifies `GET /api/v1/system/health` before emitting `backend:ready`.
     - Runs background watchdog detecting crashes/exits and performing bounded restarts (`MAX_RESTART_ATTEMPTS = 3`, exponential backoff `1s, 2s, 4s`), emitting `backend:crashed`, `backend:ready`, and `backend:failed`.
     - Executes graceful shutdown on app exit (`POST /api/v1/system/shutdown`, drop stdin, 5s grace wait, forced `kill()` fallback).
   - `lib.rs`: Exposes `get_backend_connection` and `restart_backend` Tauri IPC commands and wires `RunEvent::ExitRequested` / `RunEvent::Exit` shutdown.

5. **Frontend Runtime Connection Manager (`apps/desktop/src`)**
   - `src/lib/tauri/backend.ts`: Typed Tauri IPC bridge and event subscriptions (`backend:ready`, `backend:crashed`, `backend:failed`).
   - `src/lib/api/client.ts`: Authenticated `fetch` loopback client (`X-DayFlow-Token` header, `credentials: "omit"`, zero token logging, zero hardcoded ports).
   - `src/features/runtime/BackendProvider.tsx`: State machine (`starting` → `verifying` → `ready` | `disconnected` | `failed`) that verifies backend health before rendering the operational shell and handles crash recovery and manual restart.
   - `src/App.tsx`: Renders startup, disconnected/reconnecting, failure, and verified operational runtime shell states.

6. **Architecture Enforcement (`apps/backend/src/test`)**
   - `ModuleBoundaryArchTest.java` (ArchUnit): Enforces modular monolith package rules (`common` independent of feature modules, `security` depends only on `common`, no cross-module repository access).

---

## 2. Files Created & Modified

### Backend (`apps/backend`)
- **Created:**
  - `src/main/java/com/dayflow/zero/common/DataDirectoryEnvironmentPostProcessor.java`
  - `src/main/java/com/dayflow/zero/common/ApiError.java`
  - `src/main/java/com/dayflow/zero/common/ApiException.java`
  - `src/main/java/com/dayflow/zero/common/SqliteExceptionTranslator.java`
  - `src/main/java/com/dayflow/zero/common/JdbcConfiguration.java`
  - `src/main/java/com/dayflow/zero/common/GlobalExceptionHandler.java`
  - `src/main/java/com/dayflow/zero/security/SecurityProperties.java`
  - `src/main/java/com/dayflow/zero/security/SessionTokenHolder.java`
  - `src/main/java/com/dayflow/zero/security/LocalSecurityFilter.java`
  - `src/main/java/com/dayflow/zero/system/repository/SystemSettingsRepository.java`
  - `src/main/java/com/dayflow/zero/system/SystemService.java`
  - `src/main/java/com/dayflow/zero/system/ShutdownService.java`
  - `src/main/java/com/dayflow/zero/system/ReadinessAnnouncer.java`
  - `src/main/java/com/dayflow/zero/system/ParentProcessWatchdog.java`
  - `src/main/java/com/dayflow/zero/system/SystemController.java`
  - `src/main/resources/META-INF/spring.factories`
  - `src/test/java/com/dayflow/zero/security/SecurityFilterIntegrationTest.java`
  - `src/test/java/com/dayflow/zero/system/SystemEndpointsIntegrationTest.java`
  - `src/test/java/com/dayflow/zero/ModuleBoundaryArchTest.java`
- **Modified:**
  - `src/main/resources/application.yml`
  - `src/test/java/com/dayflow/zero/FoundationVerificationTest.java`

### Desktop & Tauri (`apps/desktop`)
- **Created:**
  - `src-tauri/src/lock.rs`
  - `src-tauri/src/http_client.rs`
  - `src-tauri/src/supervisor.rs`
  - `src/lib/tauri/backend.ts`
  - `src/lib/api/client.ts`
  - `src/features/runtime/BackendProvider.tsx`
  - `src/features/runtime/BackendProvider.test.tsx`
- **Modified:**
  - `src-tauri/Cargo.toml` (added `getrandom = "0.3"`, MIT OR Apache-2.0)
  - `src-tauri/src/lib.rs`
  - `package.json` (added `vitest`, `@testing-library/react`, `jsdom` devDependencies — all MIT)
  - `vite.config.ts`
  - `src/App.tsx`

### Contracts
- **Modified:** `packages/contracts/openapi.yaml` (added `GET`/`PATCH /api/v1/system/settings` and `SettingsResponse`).

---

## 3. Verification, Test & Build Results (All Actually Executed)

| Suite / Command | Toolchain | Result | Key Verified Behaviors |
| :--- | :--- | :--- | :--- |
| `mvn clean package` (`apps/backend`) | OpenJDK `21.0.10`, Maven `3.9.12` | **PASS (18/18 tests)** | `FoundationVerificationTest` (5/5: `0700` dir creation, WAL/FK/synchronous/busy_timeout, Flyway V1, `DataIntegrityViolationException`, FTS5, rollback), `SecurityFilterIntegrationTest` (7/7: missing/invalid/query token, DNS-rebinding `Host`, disallowed `Origin`, Tauri `Origin` + CORS preflight, stdin reader), `SystemEndpointsIntegrationTest` (3/3: health, diagnostics, settings persistence, stdin EOF watchdog), `ModuleBoundaryArchTest` (3/3). Packaged `dayflow-zero-backend-0.1.0-SNAPSHOT.jar`. |
| `pnpm test` (`apps/desktop`) | Node `v26.11.1`, Vitest `3.2.7` | **PASS (4/4 tests)** | Startup → health verification → ready shell; zero token exposure; crash/disconnected → automatic recovery; failure + manual restart; refusal to hardcode port outside Tauri. |
| `pnpm typecheck && pnpm build` | TypeScript `5.9.3`, Vite `6.4.6` | **PASS** | 0 TS errors; production bundle built (`316ms`). |
| `cargo test` (`apps/desktop/src-tauri`) | Rust `1.98.0`, OpenJDK `21.0.10` | **PASS (5/5 tests)** | `SingleInstanceLock`, loopback `http_client`, 256-bit token generator, `READY` parser, and **real Java 21 JAR launch → health check → SIGKILL crash detection → automatic restart with new token → graceful shutdown** (`4.22s`). |
| `cargo build` (`apps/desktop/src-tauri`) | Rust `1.98.0` | **PASS** | Built `target/debug/dayflow-zero-desktop` (`0.67s`). |
| **Live macOS Desktop Launch E2E** | `dayflow-zero-desktop` + OpenJDK `21.0.10` | **PASS** | Launched actual macOS Tauri binary → spawned Java `21.0.10` backend → received token via stdin → created `0700` data dir → applied Flyway V1 (`0.001s`) → bound ephemeral port (`59178`) → started in `1.139s` → handled authenticated HTTP requests → on app termination, backend checkpointed WAL (`dayflow.db` passed `PRAGMA integrity_check = ok`, zero lingering `-wal`/`-shm` files) and exited with **zero orphan backend processes**. |

---

## 4. Known Limitations & Remaining Risks

1. **Dev Toolchain Defaults on Host Machine:** `rustup` still has no global default toolchain set (we passed `RUSTUP_TOOLCHAIN=1.98.0-aarch64-apple-darwin` without modifying user globals), and default `PATH` still points to Oracle JDK 23 (use `JAVA_HOME=/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home`).
2. **Bundled `jlink` JRE Deferred to Phase 16:** `resolve_java_bin()` already supports a bundled `resources/jre/bin/java` runtime for zero-prerequisite consumer installers; generating and bundling the `jlink` image is scheduled for Phase 16 (Packaging).
3. **`commons-logging` Transitive Notice:** Apache PDFBox pulls `commons-logging:1.3.4`, causing a benign Spring JCL log notice on startup; excluding `commons-logging` from `pdfbox` in `pom.xml` is a trivial cleanup in Phase 2/9.
4. **Minor Rust Dead-Code Warnings:** `ReadyEvent.pid` and `SingleInstanceLock::path()` emit 3 benign dead-code warnings in dev builds; can be cleaned up or used in diagnostics logging in Phase 2.

---

## 5. Exact Instructions to Run Locally (macOS)

```bash
# 1. Ensure Java 21 and Rust default toolchain are active
export JAVA_HOME="/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home"
rustup default 1.98.0-aarch64-apple-darwin   # or: rustup default stable

# 2. Build the local Java 21 backend JAR (runs all 18 tests + ArchUnit)
cd apps/backend
mvn clean package

# 3. Launch the DayFlow Zero Tauri desktop app (starts Vite + Tauri + supervised Java backend)
cd ../desktop
pnpm install
pnpm tauri dev
```

When you close the DayFlow Zero desktop window, Tauri automatically triggers graceful shutdown (`POST /api/v1/system/shutdown` + stdin EOF) and checkpoints the SQLite WAL cleanly.
