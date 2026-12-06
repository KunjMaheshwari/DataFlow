# DayFlow Zero — Phase 13 Performance Baseline & Optimization

**Date:** 2026-12-06  
**Environment:** macOS Apple Silicon (`arm64`), OpenJDK `21.0.10`, SQLite `3.49` (WAL + FTS5)

## 1. Measured Baseline & Post-Optimization Results

| Workload | Measured Metric | Notes / Verification |
|---|---|---|
| Backend Startup (Spring Boot + Flyway V1–V9) | `~1.3 s` | Real packaged JAR cold start on ephemeral loopback port |
| Global Search Bulk Index (5,400 rows) | `3,011 ms` | `GlobalSearchIntegrationTest` |
| Global Search Exact Title Match (5,400 rows) | `1 ms` | `EXPLAIN QUERY PLAN`: FTS5 virtual table + `search_metadata` PK index |
| Global Search Filtered Body Match (5,400 rows) | `< 1 ms` (`0 ms`) | Zero full-table scans |
| Global Search Update / Delete / 8-Thread Concurrent | `1 ms` / `1 ms` / `1 ms` | WAL + `busy_timeout=5000`, zero lock contention |
| Productivity Analytics (4 endpoints, 504 tasks) | `10 ms` total | `AnalyticsIntegrationTest` indexed SQLite aggregations |
| Local Backup Creation (`VACUUM INTO` + Vault ZIP + SHA-256) | `13–27 ms` | `BackupAndRecoveryIntegrationTest` |
| Local Backup Restore (Validate + Pre-Restore + Atomic Swap + Integrity/FK + FTS5 Rebuild) | `63–76 ms` | `BackupAndRecoveryIntegrationTest` |
| Frontend Production Build (`vite build`) | `847 ms` | Split into `vendor-tauri` (`1.12 kB`), `vendor-react` (`4.22 kB`), `vendor-icons` (`39.76 kB`), `index` (`581.88 kB` / `147.79 kB` gzip) |

## 2. Optimizations Applied in Phase 13
- **Atomic SQLite Restore Swap:** Replaced `Files.copy` with temp-sibling copy + `Files.move(..., ATOMIC_MOVE)` + HikariCP `softEvictConnections()` to eliminate WAL/pool race conditions.
- **Vite Vendor Chunk Splitting:** Configured `build.rollupOptions.output.manualChunks` in `apps/desktop/vite.config.ts` to separate React, Lucide icons, and Tauri API into cacheable vendor chunks while preserving synchronous route transitions.
