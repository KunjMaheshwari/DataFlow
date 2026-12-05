# Dependency Licenses, Compatibility & Technical Risk Audit — DayFlow Zero

- **Project License:** Apache License 2.0 (`Apache-2.0`)
- **Audit Scope:** All core desktop, backend, build, and optional local runtime dependencies.
- **Policy:** Zero mandatory paid dependencies. Every bundled dependency must carry an OSI-approved open-source license compatible with Apache-2.0 redistribution.

---

## 1. Complete Dependency License Inventory

### 1.1 Desktop Shell (`apps/desktop`)

| Dependency | Role | License | Apache-2.0 Compatible? | Notes |
| :--- | :--- | :--- | :--- | :--- |
| **Tauri 2** (`tauri`, `@tauri-apps/api`, CLI) | Native desktop shell | MIT OR Apache-2.0 | Yes | Dual-licensed |
| **React & React DOM** | UI library | MIT | Yes | |
| **TypeScript** | Static typing | Apache-2.0 | Yes | Dev/build dependency |
| **Vite** | Frontend bundler & dev server | MIT | Yes | Dev/build dependency |
| **Tailwind CSS** | Utility-first CSS framework | MIT | Yes | |
| **shadcn/ui** | Accessible UI component templates | MIT | Yes | Copied into source tree |
| **Radix UI Primitives** | Headless accessible primitives (used by shadcn/ui) | MIT | Yes | |
| **Lucide React** | Icon library | ISC | Yes | Permissive, MIT-equivalent |
| **clsx / tailwind-merge** | Classname utilities | MIT | Yes | |
| **Rust std / serde / tokio** | Tauri native host crates | MIT OR Apache-2.0 | Yes | |

### 1.2 Local Backend (`apps/backend`)

| Dependency | Role | License | Apache-2.0 Compatible? | Notes |
| :--- | :--- | :--- | :--- | :--- |
| **Eclipse Temurin JDK 21** | Java 21 LTS runtime (bundled via `jlink`) | GPLv2 with Classpath Exception | Yes | **Must use Temurin/OpenJDK, NOT Oracle JDK** |
| **Spring Boot 3.4.x** | Application framework & embedded Tomcat | Apache-2.0 | Yes | Embedded Tomcat is Apache-2.0 |
| **Spring JDBC** (`spring-boot-starter-jdbc`) | SQLite data access (`JdbcClient`) | Apache-2.0 | Yes | Avoids Hibernate/JPA overhead |
| **HikariCP** | JDBC connection pooling | Apache-2.0 | Yes | Default in Spring Boot |
| **SQLite JDBC** (`org.xerial:sqlite-jdbc`) | Embedded SQLite 3 driver + native libs | Apache-2.0 (SQLite core is Public Domain) | Yes | Bundles cross-platform native SQLite |
| **Flyway Core** (`org.flywaydb:flyway-core`) | Schema migrations (SQLite built into `flyway-core` 10.x) | Apache-2.0 (Community Edition) | Yes | **Avoid Flyway Teams/Enterprise features** |
| **Apache PDFBox 3.x** | PDF text & metadata extraction | Apache-2.0 | Yes | **Do NOT add `jai-imageio-jpeg2000`** |
| **Jackson** | JSON serialization | Apache-2.0 | Yes | Included in Spring Boot Web |
| **SLF4J + Logback** | Structured local logging | MIT (SLF4J) / EPL-1.0 or LGPL-2.1 (Logback) | Yes | Logback dual-licensed EPL-1.0 / LGPL-2.1 (compatible as unmodified dependency) |
| **JUnit 5 / ArchUnit** | Testing & module boundary enforcement | EPL-2.0 / Apache-2.0 | Yes | Test scope only |

### 1.3 Optional External Local Runtimes (Not Mandatory)

| Runtime | Role | License | Bundled? | Notes |
| :--- | :--- | :--- | :--- | :--- |
| **Tesseract OCR** | Local image & scanned-PDF OCR | Apache-2.0 | Optional (CLI subprocess) | `tessdata_fast` language packs are Apache-2.0 |
| **Ollama** | Optional local LLM inference server | MIT | No (user-installed) | User chooses and pulls models independently |

---

## 2. Incompatible Dependencies & Licensing Concerns Identified

| # | Concern | Severity | Decision / Mitigation |
| :--- | :--- | :--- | :--- |
| **L-01** | **Oracle JDK License (NFTC)** — Oracle's commercial JDK distribution is *not* an OSI-approved open-source license and restricts redistribution. | **High** | Standardize strictly on **Eclipse Temurin 21 LTS** (GPLv2 + Classpath Exception) for CI builds and `jlink` desktop bundles. |
| **L-02** | **Flyway Community vs. Teams/Enterprise License** — Flyway Community Edition (`flyway-core`, which includes SQLite support in 10.x) is Apache-2.0, while Flyway Teams/Enterprise artifacts carry proprietary licenses. | **Medium** | Explicitly depend only on Apache-2.0 `org.flywaydb:flyway-core`. Never use Teams-only features (e.g., `U` undo migrations). Note: `flyway-database-sqlite` does not exist as a separate Maven Central artifact in Flyway 10.x. |
| **L-03** | **PDFBox JPEG2000 Plugin (`jai-imageio-jpeg2000`)** — Carries a non-OSI Sun Research / BSD-variant license incompatible with strict FOSS distributions. | **Medium** | **Prohibited.** Use core Apache PDFBox 3.x (Apache-2.0) and optionally Apache-2.0 `pdfbox-jbig2` or BSD-3-Clause `TwelveMonkeys` if extended image decoding is needed. |
| **L-04** | **LLM Model Weights Licensing (Ollama)** — While Ollama itself is MIT, popular model weights (e.g., Llama Community License, Gemma Terms) have non-OSI usage terms. | **Medium** | DayFlow Zero **never bundles or redistributes** model weights. Users install Ollama and pull models of their own choosing (we recommend Apache-2.0 models like Qwen/Mistral in docs). |
| **L-05** | **Logback Dual License (EPL-1.0 / LGPL-2.1)** — Weak copyleft if modified. | **Low** | Consumed strictly as an unmodified Maven dependency; preserve license notices in `THIRD_PARTY_LICENSES` during Phase 5 packaging. |
| **L-06** | **AGPL / Commercial Cloud SDKs** — Any AGPL library or cloud SDK (AWS, Firebase, OpenAI, Sentry, PostHog) violates core principles or Apache-2.0 compatibility. | **High** | Explicitly banned; enforce via `license-maven-plugin` and `pnpm licenses` audit in CI. |

---

## 3. Technical Risks & Mitigations

| Risk ID | Risk Description | Likelihood | Impact | Mitigation Strategy |
| :--- | :--- | :--- | :--- | :--- |
| **R-01** | **JVM Memory & Cold-Start Overhead:** Spring Boot + JVM can consume 200–350 MB RAM and take 2–3s to start on older laptops. | Medium | High | Use Spring JDBC (no Hibernate/JPA), tune JVM flags (`-Xmx256m -XX:+UseSerialGC` or G1GC benchmarked), keep starter set minimal, evaluate Spring AOT + AppCDS in Phase 5. |
| **R-02** | **SQLite `SQLITE_BUSY` Write Contention:** Concurrent background workers (OCR, reminder scheduler, user UI writes) can trigger SQLite lock errors. | High | High | Enable `PRAGMA journal_mode=WAL`, `PRAGMA busy_timeout=5000`, serialize writes through a single-connection HikariCP pool (`maximum-pool-size=1`), and keep transactions short (never hold DB transactions open during PDFBox/Tesseract/Ollama I/O). |
| **R-03** | **Orphan Java Sidecar Process:** If the Tauri desktop app crashes or is force-killed (`SIGKILL`), the Java child process could stay alive holding the SQLite lock. | Medium | High | Pass parent PID to Java backend + monitor stdin EOF; backend self-terminates within 2s if stdin closes or parent PID disappears. |
| **R-04** | **Tesseract Cross-Platform Availability & Performance:** Tesseract is not pre-installed on macOS/Windows, and OCR on 50-page scanned PDFs is CPU-intensive. | High | Medium | Treat Tesseract as an optional local CLI detected at runtime; run OCR asynchronously in a bounded 1-thread queue with per-page timeout (30s) and clear UI status when absent. |
| **R-05** | **Bundled JRE Installer Size:** A full JDK is ~200 MB, bloating desktop downloads. | Medium | Medium | Use `jlink` in Phase 5 to build a custom minimal JRE containing only required Java modules (~45–60 MB compressed). |
| **R-06** | **Local Dev Toolchain Drift (Observed in Phase 0):** Host machine currently has Oracle JDK 23/24 (not Temurin 21), no default `rustup` toolchain set, and no `tesseract` installed. | High | Low | Document exact setup in `DEVELOPMENT.md`, set `<maven.compiler.release>21</maven.compiler.release>` in `pom.xml`, and add environment pre-flight script. |
| **R-07** | **SQLite FTS5 Availability in `sqlite-jdbc`:** Older or custom SQLite builds omit FTS5. | Low | High | Pin `org.xerial:sqlite-jdbc` >= 3.47.x (compiled with FTS5) and add an automated integration test verifying `CREATE VIRTUAL TABLE ... USING fts5`. |
