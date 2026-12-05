# ADR-0006: Content-Addressed Vault, Apache PDFBox, and Tesseract CLI Subprocess

- **Status:** Accepted
- **Date:** 2026-12-05

## Context
DayFlow Zero allows users to attach PDFs and images (receipts, bills, scanned notes) and search their text offline. Storing large binary blobs inside SQLite degrades DB performance and bloats WAL/backups, while JNI bindings to native C++ OCR libraries (`libtesseract`) introduce cross-platform ABI crash risks.

## Decision
1. **Content-Addressed Local Vault:** Store uploaded files outside SQLite at `DAYFLOW_DATA_DIR/vault/<sha256-prefix>/<sha256>`, deduplicating identical files and eliminating filename-based path traversal or shell-injection risks.
2. **Apache PDFBox 3.x (Apache-2.0):** Perform in-process PDF text extraction and page rendering for scanned PDFs. Strictly prohibit non-OSI `jai-imageio-jpeg2000`.
3. **Tesseract OCR via CLI Subprocess:** Invoke the local `tesseract` binary (Apache-2.0) via `ProcessBuilder` with explicit argument arrays, validated language codes, per-page timeouts (30s), and a bounded background worker queue. Degrade gracefully (`SKIPPED_NO_ENGINE`) if Tesseract is not installed.

## Alternatives Considered
- **Storing blobs in SQLite `BLOB` columns:** Rejected due to DB size bloat and slower `VACUUM INTO` / WAL checkpoints.
- **Tess4J (JNA/JNI native bindings):** Rejected because native C++ crashes in `libtesseract`/`libleptonica` bring down the entire JVM and native library packaging across macOS arm64/x64, Windows, and Linux is brittle.

## Consequences
- **Positive:** Compact SQLite database, crash-isolated OCR, zero filename injection surface, pure-Java backend binary.
- **Negative:** Requires users to install `tesseract` (or an optional helper package in Phase 5) to enable OCR on scanned images; regular text PDFs always work out-of-the-box via PDFBox.
