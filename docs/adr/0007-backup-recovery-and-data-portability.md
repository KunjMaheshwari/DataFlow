# ADR-0007: Online SQLite `VACUUM INTO` Backups, Integrity Manifests, and Open Export

- **Status:** Accepted
- **Date:** 2026-12-05

## Context
In a local-first application with no cloud server, data loss due to disk corruption, accidental deletion, or botched upgrades is catastrophic. Raw file copies of a live SQLite WAL database can produce corrupted backups.

## Decision
1. **Atomic Online Snapshots:** Use SQLite's built-in `VACUUM INTO '<staging-file>'` command to produce a clean, defragmented, transactionally consistent database snapshot without stopping user reads.
2. **Self-Contained Verified Archives (`.dayflow-backup.zip`):** Bundle the verified SQLite snapshot (`PRAGMA integrity_check`), referenced vault blobs, and a `manifest.json` containing SHA-256 checksums and schema version metadata.
3. **Safety Snapshots:** Automatically create a `PRE_MIGRATION` snapshot before applying new Flyway migrations and a `PRE_RESTORE` rollback snapshot before restoring any backup.
4. **Open Export:** Provide a one-click Markdown + JSON + original-attachments export so users can leave DayFlow Zero at any time with zero lock-in.

## Alternatives Considered
- **Raw `cp dayflow.db` file copy:** Rejected. Unsafe under WAL mode; risks silent corruption if `-wal` frames are mid-write.
- **Cloud Backup Integration:** Rejected as a built-in dependency to uphold zero mandatory external services; users can point the local backup target folder to any external drive or personal sync folder.

## Consequences
- **Positive:** Rock-solid local disaster recovery, verifiable backup integrity, and true data ownership.
- **Negative:** Full backups including large vaults can take disk space (mitigated by configurable retention policy: 7 daily + 4 weekly).
