package com.dayflow.zero.backup.domain;

import java.time.Instant;
import java.util.List;

/**
 * Pure, framework-independent domain models for Local Backup & Disaster Recovery (Phase 13).
 */
public final class BackupModels {

    public static final int MANIFEST_FORMAT_VERSION = 1;
    public static final int MAX_RESTORE_FILES = 10_000;
    public static final long MAX_RESTORE_BYTES = 2L * 1024 * 1024 * 1024; // 2 GB

    private BackupModels() {}

    public record ManifestFileEntry(
            String relativePath,
            long sizeBytes,
            String sha256
    ) {}

    public record BackupManifest(
            int formatVersion,
            String backupId,
            String appVersion,
            String dbSchemaVersion,
            String triggerType,
            Instant createdAt,
            String dbSha256,
            long dbSizeBytes,
            int vaultFileCount,
            long totalVaultBytes,
            List<ManifestFileEntry> files
    ) {}

    public record BackupRecord(
            String id,
            String fileName,
            String filePath,
            long byteSize,
            String sha256,
            String triggerType,
            String status,
            String errorMessage,
            Instant createdAt,
            boolean fileExists
    ) {}

    public record BackupDetails(
            BackupRecord record,
            BackupManifest manifest
    ) {}

    public record BackupValidationResult(
            boolean valid,
            String backupId,
            String schemaVersion,
            String appVersion,
            int verifiedFileCount,
            long totalBytes,
            boolean archiveChecksumOk,
            boolean dbIntegrityOk,
            boolean foreignKeysOk,
            List<String> errors
    ) {}

    public record BackupRestoreResult(
            boolean restored,
            String restoredBackupId,
            String preRestoreSnapshotId,
            boolean dbIntegrityOk,
            boolean foreignKeysOk,
            long reindexedSearchCount,
            String message
    ) {}

    public record BackupCancelResult(
            String jobId,
            boolean cancelled
    ) {}

    public record RetentionCleanupResult(
            int deletedCount,
            List<String> deletedIds
    ) {}
}
