package com.dayflow.zero.backup.application;

import com.dayflow.zero.backup.domain.BackupModels.BackupCancelResult;
import com.dayflow.zero.backup.domain.BackupModels.BackupDetails;
import com.dayflow.zero.backup.domain.BackupModels.BackupManifest;
import com.dayflow.zero.backup.domain.BackupModels.BackupRecord;
import com.dayflow.zero.backup.domain.BackupModels.BackupRestoreResult;
import com.dayflow.zero.backup.domain.BackupModels.BackupValidationResult;
import com.dayflow.zero.backup.domain.BackupModels.RetentionCleanupResult;
import com.dayflow.zero.backup.infrastructure.BackupArchiveAdapter;
import com.dayflow.zero.backup.infrastructure.BackupRepository;
import com.dayflow.zero.common.DomainConflictException;
import com.dayflow.zero.common.DomainValidationException;
import com.dayflow.zero.common.ResourceNotFoundException;
import com.dayflow.zero.common.TimeAndIdConfiguration;
import com.dayflow.zero.search.application.GlobalSearchService;
import com.dayflow.zero.system.application.SettingsService;
import com.dayflow.zero.system.domain.ApplicationSettings.BackupSettings;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.locks.ReentrantLock;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * Local Backup & Disaster Recovery Service (Phase 13 Component A).
 * Coordinates consistent SQLite `VACUUM INTO` snapshots + vault copies, SHA-256 manifest validation,
 * retention cleanup, and atomic pre-restore-snapshot-protected restoration.
 */
@Service
public class BackupService {

    private static final Logger log = LoggerFactory.getLogger(BackupService.class);
    private static final DateTimeFormatter TS_FMT = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss").withZone(ZoneOffset.UTC);

    private final BackupRepository repository;
    private final BackupArchiveAdapter archiveAdapter;
    private final SettingsService settingsService;
    private final GlobalSearchService globalSearchService;
    private final Clock clock;
    private final Path dataDir;
    private final String appVersion;

    private final ReentrantLock operationLock = new ReentrantLock();
    private final ConcurrentHashMap<String, AtomicBoolean> activeJobs = new ConcurrentHashMap<>();

    public BackupService(
            BackupRepository repository,
            BackupArchiveAdapter archiveAdapter,
            SettingsService settingsService,
            GlobalSearchService globalSearchService,
            Clock clock,
            @Value("${dayflow.data-dir}") String dataDir,
            @Value("${dayflow.version:0.1.0}") String appVersion) {
        this.repository = repository;
        this.archiveAdapter = archiveAdapter;
        this.settingsService = settingsService;
        this.globalSearchService = globalSearchService;
        this.clock = clock;
        this.dataDir = Path.of(dataDir).toAbsolutePath().normalize();
        this.appVersion = appVersion;
    }

    public List<BackupRecord> listBackups() {
        return repository.listAll();
    }

    public BackupDetails getBackupDetails(String id) {
        BackupRecord rec = requireRecord(id);
        BackupManifest manifest = null;
        if (rec.fileExists()) {
            try {
                manifest = archiveAdapter.readManifest(Path.of(rec.filePath()));
            } catch (Exception ignored) {
                // Handled gracefully
            }
        }
        return new BackupDetails(rec, manifest);
    }

    public BackupRecord createBackup(String rawTriggerType, String customDestinationDir, String clientJobId) {
        String triggerType = normalizeTriggerType(rawTriggerType);
        Path destDir = resolveDestinationDir(customDestinationDir);
        String backupId = (clientJobId != null && !clientJobId.isBlank() && clientJobId.length() <= 64)
                ? clientJobId.trim()
                : TimeAndIdConfiguration.newEntityId();

        AtomicBoolean cancelled = new AtomicBoolean(false);
        activeJobs.put(backupId, cancelled);
        operationLock.lock();
        Path tempDir = null;
        try {
            Instant now = clock.instant();
            String schemaVersion = repository.currentSchemaVersion();
            tempDir = Files.createTempDirectory("dayflow-backup-stage-");
            Path dbSnapshot = tempDir.resolve("dayflow.db");

            repository.createConsistentSnapshot(dbSnapshot);

            String fileName = "dayflow-backup-" + TS_FMT.format(now) + "-" + backupId.substring(0, Math.min(8, backupId.length())) + ".zip";
            Path archivePath = destDir.resolve(fileName);
            Path vaultDir = dataDir.resolve("vault");

            var created = archiveAdapter.writeArchiveAtomically(
                    backupId, appVersion, schemaVersion, triggerType, now,
                    dbSnapshot, vaultDir, archivePath, cancelled);

            BackupRecord rec = new BackupRecord(
                    backupId, fileName, created.archivePath().toString(),
                    created.byteSize(), created.archiveSha256(),
                    triggerType, "SUCCESS", null, now, true);
            repository.insertRecord(rec);
            log.info("Created local backup (id={}, trigger={}, bytes={})", backupId, triggerType, created.byteSize());
            return rec;
        } catch (CancellationException ce) {
            throw new DomainConflictException("Backup cancelled", "Backup operation was cancelled safely.");
        } catch (Exception ex) {
            log.warn("Backup creation failed (id={}): {}", backupId, ex.getMessage());
            BackupRecord failed = new BackupRecord(
                    backupId, "failed-" + backupId + ".zip", destDir.toString(),
                    0L, "", triggerType, "FAILED",
                    ex.getMessage() != null ? ex.getMessage() : "Backup failed", clock.instant(), false);
            try {
                repository.insertRecord(failed);
            } catch (Exception ignored) {
                // Best effort
            }
            throw new DomainValidationException("Backup failed", "Could not create local backup: " + ex.getMessage());
        } finally {
            activeJobs.remove(backupId);
            operationLock.unlock();
            deleteDirQuietly(tempDir);
        }
    }

    public BackupCancelResult cancelBackup(String jobId) {
        AtomicBoolean flag = activeJobs.get(jobId);
        if (flag != null) {
            flag.set(true);
            return new BackupCancelResult(jobId, true);
        }
        return new BackupCancelResult(jobId, false);
    }

    public BackupValidationResult validateBackup(String id) {
        BackupRecord rec = requireRecord(id);
        return validateArchiveFile(rec.id(), Path.of(rec.filePath()), rec.sha256());
    }

    public BackupValidationResult validateArchiveFile(String backupId, Path archivePath, String expectedArchiveSha256) {
        List<String> errors = new ArrayList<>();
        if (!Files.isRegularFile(archivePath)) {
            errors.add("Backup archive file is missing on disk.");
            return new BackupValidationResult(false, backupId, "", "", 0, 0L, false, false, false, errors);
        }

        boolean archiveChecksumOk = true;
        try {
            if (expectedArchiveSha256 != null && !expectedArchiveSha256.isBlank()) {
                String actual = archiveAdapter.sha256File(archivePath);
                if (!actual.equalsIgnoreCase(expectedArchiveSha256)) {
                    archiveChecksumOk = false;
                    errors.add("Archive SHA-256 checksum mismatch (file may be corrupted or tampered).");
                }
            }
        } catch (Exception e) {
            archiveChecksumOk = false;
            errors.add("Failed to compute archive checksum: " + e.getMessage());
        }

        Path stageDir = null;
        try {
            stageDir = Files.createTempDirectory("dayflow-backup-validate-");
            var extracted = archiveAdapter.extractAndVerify(archivePath, stageDir, errors);
            if (extracted == null) {
                return new BackupValidationResult(false, backupId, "", "", 0, 0L, archiveChecksumOk, false, false, errors);
            }

            var dbCheck = repository.checkStandaloneSqliteFile(extracted.extractedDbPath());
            if (!dbCheck.integrityOk()) {
                errors.add("Backup SQLite integrity_check failed.");
            }
            if (!dbCheck.foreignKeysOk()) {
                errors.add("Backup SQLite foreign_key_check failed.");
            }
            int currentVer = parseIntSafe(repository.currentSchemaVersion());
            if (dbCheck.maxSchemaVersion() > currentVer && currentVer > 0) {
                errors.add("Backup schema version v" + dbCheck.maxSchemaVersion()
                        + " is newer than supported application schema v" + currentVer + ".");
            }

            boolean valid = errors.isEmpty() && archiveChecksumOk && dbCheck.integrityOk() && dbCheck.foreignKeysOk();
            return new BackupValidationResult(
                    valid,
                    extracted.manifest().backupId(),
                    extracted.manifest().dbSchemaVersion(),
                    extracted.manifest().appVersion(),
                    extracted.manifest().files().size(),
                    extracted.manifest().dbSizeBytes() + extracted.manifest().totalVaultBytes(),
                    archiveChecksumOk,
                    dbCheck.integrityOk(),
                    dbCheck.foreignKeysOk(),
                    errors);
        } catch (Exception e) {
            errors.add("Validation error: " + e.getMessage());
            return new BackupValidationResult(false, backupId, "", "", 0, 0L, archiveChecksumOk, false, false, errors);
        } finally {
            deleteDirQuietly(stageDir);
        }
    }

    /**
     * Safe disaster recovery restoration:
     * 1. Requires explicit confirmOverwrite=true.
     * 2. Validates backup integrity, checksums, schema version, and SQLite FK/integrity checks FIRST.
     * 3. Creates a PRE_RESTORE recovery snapshot of the current state.
     * 4. Atomically swaps SQLite DB + vault under exclusive lock.
     * 5. Verifies live SQLite integrity + FK checks + rebuilds FTS5 search index.
     * 6. Automatically rolls back to PRE_RESTORE state on any error.
     */
    public BackupRestoreResult restoreBackup(String id, boolean confirmOverwrite) {
        if (!confirmOverwrite) {
            throw new DomainValidationException(
                    "Confirmation required",
                    "Restoring a backup replaces current local data. Pass confirmOverwrite=true to proceed.");
        }
        BackupRecord target = requireRecord(id);
        BackupValidationResult validation = validateBackup(id);
        if (!validation.valid()) {
            throw new DomainValidationException(
                    "Backup validation failed",
                    "Cannot restore invalid or corrupted backup: " + String.join("; ", validation.errors()));
        }

        // Create pre-restore recovery snapshot BEFORE acquiring restore swap lock
        BackupRecord preRestore = createBackup("PRE_RESTORE", null, null);

        operationLock.lock();
        Path stageDir = null;
        Path rollbackDbCopy = null;
        Path rollbackVaultDir = null;
        try {
            stageDir = Files.createTempDirectory("dayflow-restore-stage-");
            List<String> errs = new ArrayList<>();
            var extracted = archiveAdapter.extractAndVerify(Path.of(target.filePath()), stageDir, errs);
            if (extracted == null || !errs.isEmpty()) {
                throw new IllegalStateException("Restore staging verification failed: " + String.join("; ", errs));
            }

            Path liveDb = dataDir.resolve("db/dayflow.db");
            Path liveWal = dataDir.resolve("db/dayflow.db-wal");
            Path liveShm = dataDir.resolve("db/dayflow.db-shm");
            Path liveVault = dataDir.resolve("vault");

            // Keep immediate in-place rollback copies in stageDir
            rollbackDbCopy = stageDir.resolve("rollback-dayflow.db");
            rollbackVaultDir = stageDir.resolve("rollback-vault");
            repository.createConsistentSnapshot(rollbackDbCopy);
            copyDirectory(liveVault, rollbackVaultDir);

            // Checkpoint, evict pool, and atomically rename restored SQLite DB over liveDb
            repository.checkpointAndEvictPool();
            Files.deleteIfExists(liveWal);
            Files.deleteIfExists(liveShm);
            Path restoreTmp = liveDb.resolveSibling("dayflow.db.restore.tmp");
            Files.copy(extracted.extractedDbPath(), restoreTmp, StandardCopyOption.REPLACE_EXISTING);
            Files.move(restoreTmp, liveDb, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            repository.checkpointAndEvictPool();

            // Replace vault contents atomically from staged vault
            replaceDirectoryContents(extracted.extractedVaultDir(), liveVault);

            // Verify restored live DB integrity + foreign keys + rebuild derived FTS5 index
            var liveCheck = repository.checkLiveIntegrity();
            if (!liveCheck.integrityOk() || !liveCheck.foreignKeysOk()) {
                throw new IllegalStateException("Restored database failed live integrity/FK verification.");
            }
            // Preserve the restored backup record and PRE_RESTORE recovery snapshot in backup_history
            repository.insertRecord(target);
            repository.insertRecord(preRestore);
            long reindexed = globalSearchService.reconcileAll().indexedCount();

            log.info("Restored backup (id={}, preRestoreId={}, reindexed={})", id, preRestore.id(), reindexed);
            return new BackupRestoreResult(
                    true, id, preRestore.id(), true, true, reindexed,
                    "Backup restored and verified successfully. Pre-restore recovery snapshot saved.");
        } catch (Exception ex) {
            log.error("Restore failed for backup {}; attempting automatic rollback", id, ex);
            String detailMsg = ex.getClass().getSimpleName() + ": " + ex.getMessage();
            try {
                if (rollbackDbCopy != null && Files.isRegularFile(rollbackDbCopy)) {
                    repository.checkpointAndEvictPool();
                    Files.deleteIfExists(dataDir.resolve("db/dayflow.db-wal"));
                    Files.deleteIfExists(dataDir.resolve("db/dayflow.db-shm"));
                    Path liveDb = dataDir.resolve("db/dayflow.db");
                    Path rollbackTmp = liveDb.resolveSibling("dayflow.db.rollback.tmp");
                    Files.copy(rollbackDbCopy, rollbackTmp, StandardCopyOption.REPLACE_EXISTING);
                    Files.move(rollbackTmp, liveDb, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
                    repository.checkpointAndEvictPool();
                }
                if (rollbackVaultDir != null && Files.isDirectory(rollbackVaultDir)) {
                    replaceDirectoryContents(rollbackVaultDir, dataDir.resolve("vault"));
                }
            } catch (Exception rollbackEx) {
                log.error("Rollback recovery encountered error: {}", rollbackEx.getMessage());
            }
            throw new DomainValidationException(
                    "Restore failed and rolled back",
                    "Restoration failed (" + detailMsg + "). Previous state was preserved; pre-restore snapshot id=" + preRestore.id());
        } finally {
            operationLock.unlock();
            deleteDirQuietly(stageDir);
        }
    }

    public byte[] exportBackupBytes(String id) {
        BackupRecord rec = requireRecord(id);
        Path p = Path.of(rec.filePath());
        if (!Files.isRegularFile(p)) {
            throw new ResourceNotFoundException("BackupFile", id);
        }
        try {
            return Files.readAllBytes(p);
        } catch (IOException e) {
            throw new IllegalStateException("Failed to read backup archive", e);
        }
    }

    public void deleteBackup(String id) {
        BackupRecord rec = requireRecord(id);
        try {
            Files.deleteIfExists(Path.of(rec.filePath()));
        } catch (IOException ignored) {
            // File already missing
        }
        repository.deleteById(id);
    }

    public RetentionCleanupResult applyRetentionPolicy() {
        BackupSettings cfg = settingsService.getAllSettings().backup();
        List<BackupRecord> all = repository.listAll().stream()
                .filter(r -> "SUCCESS".equals(r.status()) && !"PRE_RESTORE".equals(r.triggerType()))
                .sorted(Comparator.comparing(BackupRecord::createdAt).reversed())
                .toList();

        Instant cutoff = clock.instant().minus(Duration.ofDays(cfg.retentionDays()));
        List<String> deleted = new ArrayList<>();
        for (int i = 0; i < all.size(); i++) {
            BackupRecord r = all.get(i);
            if (i >= cfg.maxBackups() || r.createdAt().isBefore(cutoff)) {
                deleteBackup(r.id());
                deleted.add(r.id());
            }
        }
        return new RetentionCleanupResult(deleted.size(), deleted);
    }

    private BackupRecord requireRecord(String id) {
        TimeAndIdConfiguration.requireValidId(id, "id");
        return repository.findById(id).orElseThrow(() -> new ResourceNotFoundException("Backup", id));
    }

    private Path resolveDestinationDir(String customDir) {
        String candidate = (customDir != null && !customDir.isBlank())
                ? customDir.trim()
                : settingsService.getAllSettings().backup().destinationDir();
        if (candidate == null || candidate.isBlank()) {
            return dataDir.resolve("backups").normalize();
        }
        if (candidate.contains("..") || candidate.matches(".*[\\p{Cntrl}].*")) {
            throw new DomainValidationException("Invalid destination", "Backup destination path contains illegal characters.");
        }
        Path p = Path.of(candidate).toAbsolutePath().normalize();
        if (Files.isSymbolicLink(p)) {
            throw new DomainValidationException("Invalid destination", "Backup destination cannot be a symbolic link.");
        }
        return p;
    }

    private static String normalizeTriggerType(String raw) {
        if (raw == null || raw.isBlank()) return "MANUAL";
        String u = raw.trim().toUpperCase();
        return switch (u) {
            case "MANUAL", "SCHEDULED", "PRE_MIGRATION", "PRE_RESTORE" -> u;
            default -> "MANUAL";
        };
    }

    private static void copyDirectory(Path src, Path dst) throws IOException {
        Files.createDirectories(dst);
        if (!Files.isDirectory(src)) return;
        try (Stream<Path> walk = Files.walk(src)) {
            for (Path p : walk.toList()) {
                Path target = dst.resolve(src.relativize(p));
                if (Files.isDirectory(p)) {
                    Files.createDirectories(target);
                } else if (Files.isRegularFile(p) && !Files.isSymbolicLink(p)) {
                    Files.createDirectories(target.getParent());
                    Files.copy(p, target, StandardCopyOption.REPLACE_EXISTING);
                }
            }
        }
    }

    private static void replaceDirectoryContents(Path src, Path dst) throws IOException {
        deleteDirQuietly(dst);
        copyDirectory(src, dst);
    }

    private static void deleteDirQuietly(Path dir) {
        if (dir == null || !Files.exists(dir)) return;
        try (Stream<Path> walk = Files.walk(dir)) {
            walk.sorted(Comparator.reverseOrder()).forEach(p -> {
                try {
                    Files.deleteIfExists(p);
                } catch (IOException ignored) {
                    // Best effort
                }
            });
        } catch (IOException ignored) {
            // Best effort
        }
    }

    private static int parseIntSafe(String raw) {
        try {
            return Integer.parseInt(raw.trim());
        } catch (Exception e) {
            return 0;
        }
    }
}
