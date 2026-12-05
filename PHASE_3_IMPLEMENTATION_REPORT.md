# Phase 3 Implementation Report — Backend Foundation & Domain Architecture

- **Phase:** Phase 3 — Backend Foundation & Domain Architecture
- **Status:** Complete & Verified (Awaiting Approval for Phase 4)
- **Date:** 2026-12-05

---

## 1. Initial Architecture Assessment

Before modifying code, the existing Phase 0/1 backend (`apps/backend`) and contracts (`packages/contracts/openapi.yaml`) were inspected:
- **Preserved Intact:** `DataDirectoryEnvironmentPostProcessor`, `JdbcConfiguration` (single-writer HikariCP + `SqliteExceptionTranslator`), `LocalSecurityFilter`, `SessionTokenHolder`, `V1__init_schema.sql`, and all Phase 1 security & lifecycle guarantees.
- **Gaps Remediated in Phase 3:**
  1. Missing `X-Request-Id` correlation filter and MDC log propagation.
  2. Missing HTTP-agnostic domain exception hierarchy (`DomainException`, `DomainValidationException`, `ResourceNotFoundException`, `DomainConflictException`).
  3. Missing shared bounded pagination and allowlisted SQL sorting primitives (`Pagination`, `SortAllowlist`).
  4. Missing injectable UTC `Clock` and standardized `TimeAndIdConfiguration` entity ID helpers.
  5. Flat `com.dayflow.zero.system` layout lacked the canonical `api / application / domain / infrastructure` blueprint.
  6. `logback-spring.xml` rolling local file logging was unconfigured, and `pdfbox` emitted a transitive `commons-logging` classpath warning.
  7. `packages/contracts/openapi.yaml` still contained unimplemented Phase 0 stub paths (`/inbox`, `/tasks`, `/search`, `/backups`).
  8. ArchUnit tests needed cycle detection and strict layer-direction rules (`api` vs `infrastructure`, pure `domain`).

---

## 2. Infrastructure Implemented

- **Request Correlation (`CorrelationIdFilter`):** Highest-precedence servlet filter (`Ordered.HIGHEST_PRECEDENCE`) validating/generating `X-Request-Id`, binding SLF4J `MDC("requestId")`, echoing `X-Request-Id` on every response (including `401`/`403` security rejections), and clearing MDC in `finally`.
- **Domain Exceptions:** `DomainException`, `DomainValidationException`, `ResourceNotFoundException`, and `DomainConflictException` in `com.dayflow.zero.common`, completely independent of Spring Web/HTTP.
- **Time & Entity IDs (`TimeAndIdConfiguration`):** Injectable `Clock.systemUTC()` bean plus `newEntityId()` (UUID) and `requireValidId()`.
- **Pagination & Safe Sorting (`com.dayflow.zero.common.pagination.Pagination`):** `PageRequest` (`page >= 0`, `1 <= size <= 100`, default `25`), `PageMetadata`, `PageResponse<T>`, `SortDirection`, and `SortAllowlist` mapping API field names strictly to compile-time allowlisted SQL columns.
- **Expanded RFC 9457 Error Handling (`GlobalExceptionHandler` + `ApiError`):** Added `requestId` to `ApiError` and handlers for `DomainValidationException`, `ResourceNotFoundException`, `DomainConflictException`, `ConstraintViolationException`, `CannotAcquireLockException` (`503 DATABASE_BUSY`), and malformed request parameters.
- **Structured Local Logging (`logback-spring.xml`):** Structured ISO-8601 + `[req=<requestId>]` console & rolling local file logs (`${DAYFLOW_DATA_DIR}/logs/backend.log`, 5 MB x 5 files in non-test profiles).

---

## 3. Package Structure

Established the canonical four-layer modular monolith convention and refactored `com.dayflow.zero.system` as the reference blueprint:

```text
com.dayflow.zero.system/
├── api/
│   └── SystemController.java          # REST DTOs + @Validated boundary; zero infrastructure imports
├── application/
│   ├── SystemService.java             # @Transactional(readOnly=true)/@Transactional orchestration + Clock
│   └── ShutdownService.java           # Idempotent graceful WAL checkpoint + context close
├── domain/
│   └── SettingKey.java                # Pure value object enforcing key invariants without Spring
└── infrastructure/
    ├── SystemSettingsRepository.java  # Parameterized Spring JdbcClient queries
    ├── LocalEnvironmentProbe.java     # Filesystem/Tesseract/Ollama probe (outside DB transactions)
    ├── ReadinessAnnouncer.java        # Structured READY stdout event
    └── ParentProcessWatchdog.java     # Stdin EOF + parent PID termination monitor
```

Documented as the authoritative standard in [docs/backend/BACKEND_ENGINEERING_STANDARDS.md](./docs/backend/BACKEND_ENGINEERING_STANDARDS.md).

---

## 4. Database Conventions

- Parameterized Spring `JdbcClient` queries with explicit row mapping (no ORM/Hibernate).
- Preserved single-writer HikariCP (`maximum-pool-size: 1`), `journal_mode=WAL`, `synchronous=FULL`, `foreign_keys=on`, `busy_timeout=5000`, and `SqliteExceptionTranslator`.
- UTC ISO-8601 timestamps generated via injected `Clock.systemUTC()`.
- No speculative tables or schema changes added (`V1__init_schema.sql` untouched).

---

## 5. Transaction Architecture

- `@Transactional` / `@Transactional(readOnly = true)` placed strictly on `..application..` service methods.
- `SystemService.getDiagnostics()` is deliberately **non-transactional**, keeping filesystem walks, Tesseract CLI subprocess checks, and optional Ollama loopback probes completely outside SQLite transactions.
- Rollback on runtime exception verified in `FoundationVerificationTest`.

---

## 6. API Conventions & OpenAPI Sync

- Synchronized [packages/contracts/openapi.yaml](./packages/contracts/openapi.yaml) to document **only** the 5 implemented `/api/v1/system/*` endpoints plus shared schemas (`ApiError` with `requestId`, `FieldErrorDetail`, `PageMetadata`, `PageParam`/`SizeParam`/`SortByParam`/`SortDirectionParam`, `X-Request-Id` header, and `X-DayFlow-Token` security scheme).
- Updated [API_REFERENCE.md](./API_REFERENCE.md) and [ARCHITECTURE.md](./ARCHITECTURE.md) to stay aligned.

---

## 7. Validation & Error Handling

- Jakarta Bean Validation (`@Validated`, `@NotEmpty`) enforced at API boundaries alongside independent domain invariant validation (`SettingKey`).
- All error responses return `application/problem+json` with `code`, `title`, `status`, `detail`, `timestamp`, `requestId`, and optional `errors[]`.

---

## 8. Security Considerations

- All Phase 1 security controls remain intact (`127.0.0.1` loopback-only, ephemeral port, stdin 256-bit token, constant-time validation, strict `Host`/`Origin`/CORS, no query tokens, no cookies).
- `CorrelationIdFilter` runs at `Ordered.HIGHEST_PRECEDENCE` ahead of `LocalSecurityFilter` (`Ordered.HIGHEST_PRECEDENCE + 10`), validating `X-Request-Id` against `^[a-zA-Z0-9._-]{1,64}$` (preventing CRLF/log injection) and exposing `X-Request-Id` in CORS headers.

---

## 9. Logging & Diagnostics

- Structured local logs with `[req=<requestId>]` correlation written to console and `${DAYFLOW_DATA_DIR}/logs/backend.log` (5 MB x 5 rolling files, `0700` directory).
- Verified zero session token logging and zero `commons-logging` classpath warnings.

---

## 10. Dependencies Added or Removed

- **Added:** **None (0 new dependencies).**
- **Removed (Transitive Exclusion):** Excluded `commons-logging` from `org.apache.pdfbox:pdfbox` in `apps/backend/pom.xml` because Spring Boot provides `spring-jcl`. Zero license changes.

---

## 11. Files Created & Modified

- **Created:**
  - `apps/backend/src/main/java/com/dayflow/zero/common/CorrelationIdFilter.java`
  - `apps/backend/src/main/java/com/dayflow/zero/common/DomainException.java`
  - `apps/backend/src/main/java/com/dayflow/zero/common/DomainValidationException.java`
  - `apps/backend/src/main/java/com/dayflow/zero/common/ResourceNotFoundException.java`
  - `apps/backend/src/main/java/com/dayflow/zero/common/DomainConflictException.java`
  - `apps/backend/src/main/java/com/dayflow/zero/common/TimeAndIdConfiguration.java`
  - `apps/backend/src/main/java/com/dayflow/zero/common/pagination/Pagination.java`
  - `apps/backend/src/main/java/com/dayflow/zero/system/domain/SettingKey.java`
  - `apps/backend/src/main/java/com/dayflow/zero/system/infrastructure/SystemSettingsRepository.java`
  - `apps/backend/src/main/java/com/dayflow/zero/system/infrastructure/LocalEnvironmentProbe.java`
  - `apps/backend/src/main/java/com/dayflow/zero/system/infrastructure/ReadinessAnnouncer.java`
  - `apps/backend/src/main/java/com/dayflow/zero/system/infrastructure/ParentProcessWatchdog.java`
  - `apps/backend/src/main/java/com/dayflow/zero/system/application/SystemService.java`
  - `apps/backend/src/main/java/com/dayflow/zero/system/application/ShutdownService.java`
  - `apps/backend/src/main/java/com/dayflow/zero/system/api/SystemController.java`
  - `apps/backend/src/main/resources/logback-spring.xml`
  - `apps/backend/src/test/java/com/dayflow/zero/common/BackendFoundationUnitTest.java`
  - `docs/backend/BACKEND_ENGINEERING_STANDARDS.md`
- **Modified:**
  - `apps/backend/pom.xml`
  - `apps/backend/src/main/java/com/dayflow/zero/common/ApiError.java`
  - `apps/backend/src/main/java/com/dayflow/zero/common/GlobalExceptionHandler.java`
  - `apps/backend/src/main/java/com/dayflow/zero/security/LocalSecurityFilter.java`
  - `apps/backend/src/test/java/com/dayflow/zero/ModuleBoundaryArchTest.java`
  - `apps/backend/src/test/java/com/dayflow/zero/system/SystemEndpointsIntegrationTest.java`
  - `packages/contracts/openapi.yaml`
  - `API_REFERENCE.md`
  - `ARCHITECTURE.md`
- **Removed:** Superseded flat `apps/backend/src/main/java/com/dayflow/zero/system/{SystemController,SystemService,ShutdownService,ReadinessAnnouncer,ParentProcessWatchdog}.java` and `system/repository/`.

---

## 12. Test Execution Results (All Actually Executed with OpenJDK 21.0.10)

| Command | Result | Test Counts & Details |
| :--- | :--- | :--- |
| `JAVA_HOME=/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home mvn clean package` (`apps/backend`) | **PASS** | **25/25 tests passed** (`BackendFoundationUnitTest` 3/3, `FoundationVerificationTest` 5/5, `SecurityFilterIntegrationTest` 7/7, `SystemEndpointsIntegrationTest` 4/4, `ModuleBoundaryArchTest` 6/6 ArchUnit rules). |
| `pnpm test` (`apps/desktop`) | **PASS** | **10/10 tests passed** (`BackendProvider.test.tsx` 4/4, `DesignSystemShell.test.tsx` 6/6). |
| `JAVA_HOME=... RUSTUP_TOOLCHAIN=1.98.0-aarch64-apple-darwin cargo test` (`apps/desktop/src-tauri`) | **PASS** | **5/5 tests passed** (including real Phase 3 JAR launch, health check, SIGKILL crash recovery, and clean shutdown). |
| **Live macOS Tauri Desktop Launch E2E** | **PASS** | Launched `dayflow-zero-desktop` → Java `21.0.10` backend booted in `1.111s` on port `59812` → `logs/backend.log` created (`0700` dir) → Flyway V1 applied (`0.001s`) → clean shutdown → SQLite `PRAGMA integrity_check = ok` → **0 orphan processes**. |

---

## 13. Build Results

- **Backend (`mvn clean package`):** `BUILD SUCCESS` (`5.126s`) — packaged `dayflow-zero-backend-0.1.0-SNAPSHOT.jar`.
- **Frontend (`pnpm typecheck && pnpm build`):** 0 TS errors, production bundle built (`637ms`).
- **Tauri (`cargo check`):** `Finished dev profile` (`0.62s`).

---

## 14. Performance Considerations

- Single-writer HikariCP pool (`maximum-pool-size = 1`) eliminates `SQLITE_BUSY` deadlocks while sustaining local desktop workloads.
- Cold start measured at `1.111s` on macOS Apple Silicon with OpenJDK 21 (`-Xmx256m`).
- Bounded `Pagination.MAX_SIZE = 100` prevents accidental unbounded result fetches in future list endpoints.

---

## 15. Known Limitations & Remaining Technical Debt

1. **No Business Feature CRUD Yet (By Design):** Only the `system` module is implemented; `capture`, `commitments`, `knowledge`, `documents`, `ai`, and `backup` remain package markers until their dedicated phases.
2. **ArchUnit Cross-Module Infrastructure Rule:** As new modules (`capture`, `commitments`, etc.) are added in Phases 4+, extend `ModuleBoundaryArchTest` to guard each new module's `..infrastructure..` package (or use a slice/layered rule per module).
3. **Minor Rust Dead-Code Warnings:** 3 benign dead-code warnings remain in `apps/desktop/src-tauri` from Phase 1 (`ReadyEvent.pid`, `SingleInstanceLock::path()`).
