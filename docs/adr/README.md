# Architecture Decision Records (ADRs) — DayFlow Zero

All significant architectural decisions for DayFlow Zero are recorded here using a lightweight MADR-inspired format (Context, Decision, Alternatives Considered, Consequences).

| ADR | Title | Status |
| :--- | :--- | :--- |
| [0001](./0001-monorepo-and-modular-monolith.md) | Monorepo Structure and Modular Monolith Backend | Accepted |
| [0002](./0002-tauri-desktop-shell-with-java-local-sidecar.md) | Tauri 2 Desktop Shell with Supervised Java 21 Backend Sidecar | Accepted |
| [0003](./0003-sqlite-with-spring-jdbc-and-flyway.md) | SQLite 3 (WAL + FTS5) with Spring JDBC and Flyway | Accepted |
| [0004](./0004-local-ipc-and-backend-security-model.md) | Local-Only HTTP Security Model (Loopback + Ephemeral Port + Per-Launch Token) | Accepted |
| [0005](./0005-optional-local-ai-via-ollama.md) | Optional, Strictly Local AI Integration via Ollama | Accepted |
| [0006](./0006-document-ingestion-pdfbox-and-tesseract-ocr.md) | Content-Addressed Vault, Apache PDFBox, and Tesseract CLI Subprocess | Accepted |
| [0007](./0007-backup-recovery-and-data-portability.md) | Online SQLite `VACUUM INTO` Backups, Integrity Manifests, and Open Export | Accepted |
