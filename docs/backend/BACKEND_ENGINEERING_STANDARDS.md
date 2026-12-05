# Backend Engineering Standards — DayFlow Zero

This document is the authoritative engineering standard for all backend modules in `apps/backend` (Java 21, Spring Boot 3.4.3, Spring JDBC, SQLite, Flyway).

---

## 1. Modular Monolith Package Structure

All backend code lives in a single Spring Boot modular monolith under `com.dayflow.zero.<module>`.

Each feature module uses a clean four-layer internal structure where warranted:

```text
com.dayflow.zero.<module>/
├── api/             # REST controllers, request/response DTOs, Jakarta Bean Validation
├── application/     # Application services, use cases, @Transactional orchestration
├── domain/          # Domain models, value objects, business invariants (framework-free)
└── infrastructure/  # Spring JDBC repositories, filesystem/subprocess/HTTP adapters
```

### Enforced Module Boundary Rules (ArchUnit: `ModuleBoundaryArchTest`)
1. **No circular dependencies** between top-level modules (`com.dayflow.zero.(*)`).
2. **`common` is a shared kernel:** It must never depend on any feature module (`system`, `capture`, `commitments`, `knowledge`, `documents`, `ai`, `backup`, `security`).
3. **`security` depends only on `common`.**
4. **Controllers (`..api..`) must never directly import `..infrastructure..`** (repositories or adapters); all access goes through `..application..`.
5. **Domain (`..domain..`) must remain pure:** No dependencies on `..api..`, `..application..`, `..infrastructure..`, `org.springframework.web..`, or `org.springframework.jdbc..`.
6. **No cross-module infrastructure access:** Modules communicate only via public `..application..` services or in-process Spring events.

---

## 2. API & Validation Conventions

- **Versioning:** All REST endpoints live under `/api/v1/<resource>`.
- **No Unnecessary Success Envelopes:** Return domain DTOs directly (`200 OK`, `201 Created`, `202 Accepted`, `204 No Content`).
- **RFC 9457 Error Responses:** Every error returns `application/problem+json` using `ApiError` (`code`, `title`, `status`, `detail`, `timestamp`, `requestId`, optional `errors[]`).
- **Correlation ID:** `CorrelationIdFilter` assigns/propagates `X-Request-Id` on every request, attaches it to SLF4J `MDC` (`requestId`), echoes it on every response, and embeds it in `ApiError`.
- **Two-Layer Validation:**
  1. API boundary: Jakarta Bean Validation (`@Valid`, `@Validated`, `@NotBlank`, `@NotEmpty`, `@Size`) on request DTOs.
  2. Domain layer: Value objects and domain constructors enforce invariants via `DomainValidationException` independently of HTTP.
- **OpenAPI Sync:** `packages/contracts/openapi.yaml` must only document endpoints that actually exist and must be updated in the same PR as any API change.

---

## 3. Pagination, Sorting & Filtering Conventions

Use `com.dayflow.zero.common.pagination.Pagination`:
- **Query parameters:** `page` (`>= 0`, default `0`), `size` (`1..100`, default `25`), `sortBy` (API field name), `direction` (`asc` | `desc`, default `asc`).
- **Response shape:** `PageResponse<T>` containing `{ items: T[], page: { page, size, totalElements, totalPages, hasNext, hasPrevious } }`.
- **SQL Injection Prevention:**
  - **NEVER** concatenate untrusted user input into SQL.
  - Always use `SortAllowlist` to map public `sortBy` field names to compile-time constant SQL column names.
  - Always bind filter values via Spring `JdbcClient` named parameters (`:param`).

---

## 4. Transaction Management Rules

- Place `@Transactional` (or `@Transactional(readOnly = true)`) on `..application..` service methods — never on controllers or repositories.
- **Keep SQLite transactions short:** Never perform filesystem I/O (vault writes, backups), subprocess execution (Tesseract OCR), or HTTP calls (Ollama) inside an open database transaction.
- **Rollback:** Runtime exceptions (`DomainException`, `DataAccessException`) automatically roll back the transaction.
- Avoid nested transaction complexity (`REQUIRES_NEW`) unless a specific SQLite contention case demands it.

---

## 5. Database & Migration Conventions (SQLite + Spring JDBC + Flyway)

- **Driver & Pool:** `org.xerial:sqlite-jdbc` with HikariCP `maximum-pool-size = 1` (eliminates `SQLITE_BUSY` multi-writer contention), `journal_mode = WAL`, `synchronous = FULL`, `foreign_keys = on`, `busy_timeout = 5000`.
- **Exception Translation:** `JdbcConfiguration` wires `SqliteExceptionTranslator` so SQLite constraint errors (`19`) map to `DataIntegrityViolationException` / `DuplicateKeyException` and busy locks (`5`/`6`) map to `CannotAcquireLockException` (`503 DATABASE_BUSY`).
- **Identifiers:** Use `TimeAndIdConfiguration.newEntityId()` (UUID strings) or ULID strings stored as `TEXT PRIMARY KEY`.
- **Timestamps:** Always inject `java.time.Clock` (`Clock.systemUTC()` bean) and persist UTC ISO-8601 strings (`Instant.toString()`). Convert to local display time strictly in the frontend.
- **Migrations:** Flyway migrations live in `src/main/resources/db/migration/V<N>__<snake_case>.sql`. Never edit an already-applied migration. Update `DATABASE_SCHEMA.md` whenever schema changes are introduced.

---

## 6. Logging & Observability Standards

- Configured in `src/main/resources/logback-spring.xml`.
- Format includes ISO-8601 UTC/offset timestamp, level, thread, `[req=<requestId>]`, logger, and message.
- Rolling local file log at `${DAYFLOW_DATA_DIR}/logs/backend.log` (5 MB x 5 files) in non-test profiles.
- **Strict Redaction Policy — NEVER log:**
  - `X-DayFlow-Token` or session tokens.
  - User document contents, OCR text, or private notes.
  - Passwords, keys, or personal secrets.
- Zero external telemetry or hosted analytics.

---

## 7. Testing Standards

All tests must be deterministic, offline-capable, and executed against **OpenJDK 21**:
1. **Unit Tests:** Test domain invariants (`SettingKey`, pagination bounds, allowlists, mappers) without starting Spring.
2. **Repository & SQLite Integration Tests:** Run against a real temporary SQLite database file (never H2) to verify Flyway migrations, foreign keys, unique constraints, FTS5, and transaction rollback.
3. **API & Security Integration Tests:** Verify HTTP status codes, `X-Request-Id`, RFC 9457 `application/problem+json`, `X-DayFlow-Token`, `Host`/`Origin`/CORS lockdown, and validation errors.
4. **Architecture Tests (`ModuleBoundaryArchTest`):** Run ArchUnit on every `mvn test` build.

---

## 8. Dependency & License Control

- Prefer standard Java 21, Spring Boot, and SQLite capabilities over adding new libraries.
- Any new dependency must be OSI-approved open-source (Apache-2.0 compatible), have its transitive licenses audited, and be documented in `DEPENDENCY_LICENSES.md`.
- Paid APIs, hosted services, and proprietary SDKs are prohibited.
