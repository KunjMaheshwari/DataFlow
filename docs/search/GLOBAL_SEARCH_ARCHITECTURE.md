# Global Search & Intelligent Navigation Architecture (Phase 11)

**Module:** `com.dayflow.zero.search`  
**Migration:** `V8__global_search.sql`  
**OpenAPI Base:** `/api/v1/search*`

---

## 1. Architecture & FTS5 Reuse

Global Search reuses the existing SQLite FTS5 virtual table `search_index` (`V1__init_schema.sql`, `unicode61 remove_diacritics 2`) paired with derived filter metadata in `search_metadata` (`V8__global_search.sql`). Existing domain tables remain the sole source of truth; no second search engine or external infrastructure is introduced.

### Supported Entity Types (11)
`TASK`, `COMMITMENT`, `CALENDAR_EVENT`, `REMINDER`, `INBOX_ITEM`, `DOCUMENT`, `BILL`, `SUBSCRIPTION`, `INSURANCE`, `WARRANTY`, `EXPIRING_DOCUMENT` (plus `PERSONAL_ADMIN` group alias expanding to all 5 Personal Admin types).

---

## 2. Transactional Indexing Lifecycle & Reconciliation

- **Event-Driven Synchronous Sync:** Domain services (`TaskService`, `CommitmentService`, `CalendarService`, `ReminderService`, `InboxService`, `DocumentService`, `PersonalAdminService`) publish `DomainEntityEvents.SearchIndexUpsertEvent` / `SearchIndexRemoveEvent`. `SearchIndexEventListener` runs synchronously inside the caller's `@Transactional` SQLite transaction so domain rollbacks automatically roll back search index writes without introducing module cycles.
- **Idempotency:** Upserts perform delete-then-insert on `search_index` and `ON CONFLICT DO UPDATE` on `search_metadata`, preventing duplicate rows.
- **Reconciliation (`POST /api/v1/search/reindex`):** `GlobalSearchService.reconcileAll()` rebuilds `search_index` + `search_metadata` by reading exclusively through application-layer service interfaces.

---

## 3. Deterministic Ranking & Safe Querying

1. **Query Normalization:** Trims, collapses whitespace, strips control characters, bounds length to 200 chars, and quotes every token (`"token"*`) so special characters (`"`, `*`, `:`, `-`, `()`, `AND`/`OR`/`NOT`) and Unicode never trigger FTS5 syntax errors.
2. **Ranking Order (default `sort=relevance`):**
   - Exact title match (`LOWER(m.title) = LOWER(q)`) — rank 0
   - Title prefix match (`LOWER(m.title) LIKE LOWER(q || '%')`) — rank 1
   - SQLite FTS5 `bm25(search_index, 0.0, 0.0, 10.0, 2.0, 4.0)` (weighting `title` 10× > `tags_text` 4× > `body` 2×)
   - Tie-breaker: `m.updated_at DESC`
3. **Snippets:** Generated via `snippet(search_index, 3, '', '', '…', 18)` (never returning full document contents).

---

## 4. Security & Privacy

- **Excluded Sensitive Fields:** `policyNumber`, `serialNumber`, `documentNumber`, `paymentMethod`, `referenceId`, credentials, vault paths, and binary file contents are never indexed or returned.
- **Local Recent Queries:** `search_recent_queries` stores at most 15 local query strings and is clearable via `DELETE /api/v1/search/recent`.

---

## 5. Measured Local Performance (Real SQLite FTS5)

Measured in `GlobalSearchIntegrationTest.shouldMeasureRepresentativeDatasetSearchLatency` on macOS Apple Silicon (`arm64`, OpenJDK `21.0.10`, SQLite 3.49 WAL mode):

- **Dataset:** **5,400 rows** (2,000 tasks, 2,000 commitments, 200 calendar events, 200 Personal Admin bills, 1,000 documents with ~2.3 KB extracted text each).
- **Bulk Indexing Time (5,400 FTS5 + metadata upserts):** **3,158 ms** (~0.58 ms/row).
- **Exact Title Query (`"Quarterly Budget Review"`):** **2 ms**.
- **Filtered Extracted-Text Query (`"uniqueToken777"`, `types=DOCUMENT`):** **< 1 ms (0 ms)**.
- **Single-Row Transactional Update:** **2 ms**.
