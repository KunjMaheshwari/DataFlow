# ADR-0003: SQLite 3 (WAL + FTS5) with Spring JDBC and Flyway

- **Status:** Accepted
- **Date:** 2026-12-05

## Context
DayFlow Zero must store all structured user data locally with zero external database server, zero subscription cost, crash resilience, fast full-text search across 50,000+ records, and minimal JVM memory/startup overhead.

## Decision
1. Use **SQLite 3** (`org.xerial:sqlite-jdbc`) in **WAL mode** with `PRAGMA synchronous = FULL`, `PRAGMA foreign_keys = ON`, and `PRAGMA busy_timeout = 5000`.
2. Use **Spring JDBC** (`JdbcClient` / `NamedParameterJdbcTemplate`) instead of Hibernate/JPA.
3. Use **Flyway Community Edition** (`org.flywaydb:flyway-core`, Apache-2.0 — includes built-in SQLite support in 10.x) for deterministic versioned schema migrations.
4. Use **SQLite FTS5** for unified local full-text search across tasks, notes, tags, and extracted document text.
5. Configure HikariCP with `maximum-pool-size = 1` for serialized write safety, eliminating `SQLITE_BUSY` contention.

## Alternatives Considered
- **Hibernate / Spring Data JPA:** Rejected. Adds 30–60 MB RAM and ~500–1000 ms startup overhead, has poor native support for SQLite quirks and FTS5 virtual tables, and obscures exact SQL behavior.
- **Embedded H2 / Derby:** Rejected. SQLite is the universal open-source local-first standard with superior tooling, FTS5, `VACUUM INTO` online backup, and zero vendor lock-in.

## Consequences
- **Positive:** Fast cold start, predictable SQL, trivial single-file database ownership, native FTS5 full-text search, and zero external DB process.
- **Negative:** Requires writing explicit SQL queries and row mappers (clean and concise with Java 21 records + Spring `JdbcClient`).
