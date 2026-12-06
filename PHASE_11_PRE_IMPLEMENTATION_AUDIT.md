# DayFlow Zero — Phase 11 Pre-Implementation Audit

**Date:** 2026-12-06  
**Repository:** `/Users/kunjmaheshwari/Desktop/DataFlow`  
**Phase:** Phase 11 — Global Search & Intelligent Navigation  
**Prerequisite Verification:** Phases 0–10 are complete, tested, and approved (`PHASE_10_IMPLEMENTATION_REPORT.md`), with Flyway at `v7`.

---

## 1. Existing Search & Navigation Infrastructure

| Component | Current State | Phase 11 Reuse / Extension |
| :--- | :--- | :--- |
| `search_index` FTS5 (`V1__init_schema.sql`) | Virtual table `search_index(entity_type UNINDEXED, entity_id UNINDEXED, title, body, tags_text, tokenize='unicode61 remove_diacritics 2')`. | **Reused directly** as the sole FTS5 engine for all 11 entity types (no second search engine). |
| `DocumentRepository` (Phase 10) | Indexes `DOCUMENT` rows in `search_index`. | Unified with `SearchIndexUpsertEvent` / `SearchIndexRemoveEvent` (idempotent delete-then-insert). |
| `GlobalSearchDialog.tsx` (Phase 2) | Preview dialog with mock data, `aria-label="Search workspace"`, `Escape` close. | **Extended in place** to call live `/api/v1/search`, `/api/v1/search/recent`, `/api/v1/search/suggestions`, with filter pills, keyboard navigation, and direct route navigation. |
| `AppShell.tsx` (Phase 2) | Already binds `Cmd/Ctrl+K` to open `GlobalSearchDialog`. | Preserved directly without creating a second command palette. |
| `DomainEntityEvents.java` (Phase 7) | Synchronous intra-process Spring `ApplicationEventPublisher` events. | Extended with `SearchIndexUpsertEvent` and `SearchIndexRemoveEvent` for transactional, strictly acyclic index synchronization. |

---

## 2. Missing Entity Coverage (Pre-Phase 11)

Before Phase 11, only `DOCUMENT` was indexed in `search_index`. Ten entity types lacked global search coverage:
- `TASK`, `COMMITMENT`, `CALENDAR_EVENT`, `REMINDER`, `INBOX_ITEM`, `BILL`, `SUBSCRIPTION`, `INSURANCE`, `WARRANTY`, `EXPIRING_DOCUMENT`.

---

## 3. Privacy & Security Exclusions

The following fields are explicitly **excluded** from `search_index`, `search_metadata`, snippets, and logs:
- Insurance `policyNumber`
- Warranty `serialNumber`
- Expiring Document `documentNumber`
- Bill `paymentMethod`, `referenceId`, banking/card/UPI details
- Internal/absolute vault filesystem paths and raw binary file contents

---

## 4. Migration Strategy (`V8__global_search.sql`)

Without altering `V1`–`V7`, add:
- `search_metadata` (derived non-sensitive filter/display columns: `entity_type`, `entity_id`, `title`, `category`, `status`, `relevant_date`, `archived`, `route_id`, `updated_at`) with B-tree indexes for fast composable filtering.
- `search_recent_queries` (local bounded recent query history, max 15 entries, clearable).

---

## 5. Architectural Risks & Mitigations

| Risk | Mitigation |
| :--- | :--- |
| Module dependency cycles | Feature modules publish `common.events.DomainEntityEvents.SearchIndexUpsertEvent` / `SearchIndexRemoveEvent`; `search` listens synchronously inside the same SQLite transaction. Enforced by ArchUnit (`ModuleBoundaryArchTest`). |
| FTS5 syntax errors on special characters | Normalize queries (max 200 chars), strip control characters, and quote every token (`"term"*`) so quotes, colons, hyphens, parentheses, and `AND`/`OR`/`NOT` are treated safely as literal search terms. |
| Pre-V8 records missing from index | Provide `GlobalSearchService.reconcileAll()` (`POST /api/v1/search/reindex`) reading via application-layer service interfaces only. |
