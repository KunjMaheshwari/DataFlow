# Kunj’s Productivity App — v1.0.0 macOS Release Checklist

**Release Version:** `1.0.0`  
**Supported Platform:** macOS Apple Silicon (`aarch64-apple-darwin`, macOS 12.0+) — macOS-only release  
**Audit Date:** 2026-12-06  
**Publishing Status:** **LOCAL COMMIT & TAG ONLY — NOT PUSHED / NOT PUBLISHED**

---

## 1. Automated Quality Gates
- [x] Backend `mvn clean package`: **81/81 tests PASS** (`19/19` ArchUnit module boundary rules)
- [x] Frontend `pnpm test`: **14/14 files, 29/29 tests PASS**
- [x] Frontend `pnpm typecheck && pnpm build`: **0 TypeScript errors**, clean chunk-split bundle
- [x] Tauri Rust `cargo check && cargo test`: **7/7 tests PASS** (including live backend crash recovery)
- [x] Negative Backup/Restore tests: corrupted ZIP, invalid per-file SHA-256, missing `manifest.json`, missing `db/dayflow.db`, unsupported schema `v999`, ZIP-Slip, and mid-restore atomic rollback **ALL PASS**

## 2. Security & Dependency Audits
- [x] Maven transitive dependencies (`49` runtime artifacts via OSV.dev): **0 reachable vulnerabilities** (`78` advisories fixed via Spring Boot `3.5.16` + Tomcat `10.1.62` + Jackson `2.18.11` + Log4j API `2.25.5` + PDFBox `3.0.8`; `3` unreachable Spring 7-only advisories documented)
- [x] Rust transitive dependencies (`405` Cargo.lock crates via OSV.dev): **0 CVEs** (`1` informational unmaintained advisory `RUSTSEC-2026-0543` on transitive `chrono@0.4.45`)
- [x] npm production dependencies (`pnpm audit --prod`): **0 vulnerabilities**
- [x] Loopback-only (`127.0.0.1`), `STDIN` 256-bit `X-DayFlow-Token`, `allow-dev-origins=false` in release, least-privilege Tauri `core:default`, strict CSP verified
- [x] Zero secrets, private keys, or personal paths in tracked source files or release bundles

## 3. Desktop Packaging & Runtime Reliability
- [x] Minimal `jlink` Java 21 runtime (`47 MB`) bundled inside `Kunj’s Productivity App.app/Contents/Resources/jre`
- [x] Spring Boot backend JAR (`41 MB`) bundled inside `Kunj’s Productivity App.app/Contents/Resources/backend/dayflow-zero-backend.jar`
- [x] Official `appIcon.png` converted to `icon.icns` + PNG icon assets and `v1.0.0` metadata configured in `tauri.conf.json`
- [x] macOS Apple Silicon (`aarch64`) `.app` (`101.59 MiB`) & `.dmg` (`77.41 MiB`, `hdiutil verify` VALID) built successfully
- [x] Live packaged-app smoke test (no system Java in `PATH`/`JAVA_HOME`): first launch, data-dir creation, `V1`–`V9` Flyway migrations, `PRAGMA integrity_check=ok`, `0` FK violations, upgrade/restart persistence, and `0` orphan Java PIDs **ALL PASS**
- [x] User data stored in `~/Library/Application Support/com.dayflow.zero` — preserved across upgrades and uninstalls
- [x] 100% offline operation, zero mandatory paid APIs/accounts/subscriptions, zero telemetry by default
- [x] Non-supported platforms (`Intel Mac`, `Windows`, `Linux`) explicitly documented as unsupported in `v1.0.0`

## 4. Open-Source Launch Artifacts
- [x] `LICENSE` (Apache-2.0) & `NOTICE` (third-party attributions)
- [x] `README.md` (features, architecture, build/install instructions, data ownership)
- [x] `DEVELOPMENT.md`, `CONTRIBUTING.md`, `SECURITY.md`, `CHANGELOG.md`, `DEPENDENCY_LICENSES.md`
- [x] `.github/ISSUE_TEMPLATE/{bug_report.yml,feature_request.yml}` & `.github/PULL_REQUEST_TEMPLATE.md`
- [ ] Public Git tag / GitHub Release / repository push — **HELD FOR EXPLICIT USER APPROVAL**
