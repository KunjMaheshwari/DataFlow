# DayFlow Zero — Dependency Security Report

**Audit Date:** 2026-12-06 (Updated in Phase 14)  
**Scope:** Production npm (`pnpm audit --prod`), Maven runtime transitive dependencies (`49` artifacts via `mvn dependency:list` → OSV.dev), and Rust Cargo transitive dependencies (`405` crates in `Cargo.lock` → OSV.dev).

---

## 1. Frontend / Node.js (`apps/desktop`)
- **Command:** `cd apps/desktop && pnpm audit --prod`
- **Result:** **`No known vulnerabilities found`** (`0` Critical, `0` High, `0` Moderate, `0` Low).

## 2. Backend / Java Maven (`apps/backend`)
- **Scan Method:** Exported all `49` runtime transitive dependencies via `mvn dependency:list -DincludeScope=runtime` and queried `https://api.osv.dev/v1/querybatch`.
- **Pre-Upgrade Baseline (`spring-boot-starter-parent:3.4.3`):** `81` raw advisories across Tomcat `10.1.36`, Jackson `2.18.2`, Spring Framework `6.2.3`, Logback `1.5.16`, and Log4j API `2.24.3`.
- **Phase 14 Remediation:** Upgraded `spring-boot-starter-parent` → `3.5.16`, `tomcat.version` → `10.1.62`, `jackson-bom.version` → `2.18.11`, `log4j2.version` → `2.25.5`, `pdfbox.version` → `3.0.8`.
- **Post-Upgrade Result:** **`3` advisories remaining — `0` reachable vulnerabilities:**
  - `GHSA-549f-4rpc-3rw9` (`spring-web@6.2.19`, Moderate, fixed in `7.0.9`): XSS via JSP `EscapedErrors` — **Not reachable** (DayFlow Zero uses zero JSP views).
  - `GHSA-j9f9-w8pj-32f8` (`spring-webmvc@6.2.19`, Critical, fixed in `7.0.9`): SSE HTML fragment stream corruption — **Not reachable** (DayFlow Zero uses zero SSE/HTML fragment endpoints).
  - `GHSA-pc63-qcmh-9cmg` (`spring-webmvc@6.2.19`, Critical, fixed in `7.0.9`): `XsltView` path limitation — **Not reachable** (DayFlow Zero uses zero `XsltView` renderers).
  - Additionally, the backend binds exclusively to `127.0.0.1` and enforces a per-launch 256-bit `X-DayFlow-Token`.

## 3. Desktop Shell / Rust Cargo (`apps/desktop/src-tauri`)
- **Scan Method:** Parsed all `405` crates.io transitive packages from `Cargo.lock` and queried `https://api.osv.dev/v1/querybatch`.
- **Result:** **`0` CVEs / `0` security vulnerabilities.**
- **Informational Notice:** `1` advisory — `RUSTSEC-2026-0543` (`chrono@0.4.45 is unmaintained`), pulled in transitively by Tauri 2. Not a security vulnerability.

## 4. License Compliance
- All direct and transitive runtime dependencies remain OSI-approved and compatible with `Apache-2.0` (see [DEPENDENCY_LICENSES.md](file:///Users/kunjmaheshwari/Desktop/DataFlow/DEPENDENCY_LICENSES.md) and [NOTICE](file:///Users/kunjmaheshwari/Desktop/DataFlow/NOTICE)).
