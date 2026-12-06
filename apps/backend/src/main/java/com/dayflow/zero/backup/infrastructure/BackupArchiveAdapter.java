package com.dayflow.zero.backup.infrastructure;

import com.dayflow.zero.backup.domain.BackupModels;
import com.dayflow.zero.backup.domain.BackupModels.BackupManifest;
import com.dayflow.zero.backup.domain.BackupModels.ManifestFileEntry;
import com.dayflow.zero.common.DomainValidationException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;
import org.springframework.stereotype.Component;

/**
 * Atomic, checksum-verified ZIP archive builder and safe extractor (with strict ZIP-Slip & symlink protection).
 */
@Component
public class BackupArchiveAdapter {

    public record CreatedArchive(Path archivePath, long byteSize, String archiveSha256, BackupManifest manifest) {}

    public record ExtractedBackup(BackupManifest manifest, Path extractedDbPath, Path extractedVaultDir) {}

    private final ObjectMapper objectMapper;

    public BackupArchiveAdapter(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public CreatedArchive writeArchiveAtomically(
            String backupId,
            String appVersion,
            String dbSchemaVersion,
            String triggerType,
            Instant createdAt,
            Path consistentDbFile,
            Path vaultRootDir,
            Path targetArchivePath,
            AtomicBoolean cancelledFlag) throws IOException {

        Files.createDirectories(targetArchivePath.getParent());
        Path tempZip = targetArchivePath.resolveSibling(targetArchivePath.getFileName() + ".tmp");
        List<ManifestFileEntry> entries = new ArrayList<>();
        int vaultCount = 0;
        long totalVaultBytes = 0L;

        try {
            String dbSha = sha256File(consistentDbFile);
            long dbSize = Files.size(consistentDbFile);
            entries.add(new ManifestFileEntry("db/dayflow.db", dbSize, dbSha));

            List<Path> vaultFiles = new ArrayList<>();
            if (Files.isDirectory(vaultRootDir)) {
                try (Stream<Path> walk = Files.walk(vaultRootDir)) {
                    walk.filter(Files::isRegularFile)
                            .filter(p -> !Files.isSymbolicLink(p))
                            .filter(p -> !p.getFileName().toString().endsWith(".tmp"))
                            .sorted()
                            .forEach(vaultFiles::add);
                }
            }

            try (OutputStream fos = Files.newOutputStream(tempZip);
                 ZipOutputStream zos = new ZipOutputStream(fos)) {

                checkCancelled(cancelledFlag);
                addFileToZip(zos, consistentDbFile, "db/dayflow.db");

                for (Path vf : vaultFiles) {
                    checkCancelled(cancelledFlag);
                    String rel = "vault/" + vaultRootDir.relativize(vf).toString().replace('\\', '/');
                    if (rel.contains("..")) continue;
                    String sha = sha256File(vf);
                    long sz = Files.size(vf);
                    addFileToZip(zos, vf, rel);
                    entries.add(new ManifestFileEntry(rel, sz, sha));
                    vaultCount++;
                    totalVaultBytes += sz;
                }

                BackupManifest manifest = new BackupManifest(
                        BackupModels.MANIFEST_FORMAT_VERSION,
                        backupId, appVersion, dbSchemaVersion, triggerType, createdAt,
                        dbSha, dbSize, vaultCount, totalVaultBytes, entries);
                byte[] manifestBytes = objectMapper.writerWithDefaultPrettyPrinter()
                        .writeValueAsString(manifest)
                        .getBytes(StandardCharsets.UTF_8);
                zos.putNextEntry(new ZipEntry("manifest.json"));
                zos.write(manifestBytes);
                zos.closeEntry();
            }

            checkCancelled(cancelledFlag);
            Files.move(tempZip, targetArchivePath, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            long archiveSize = Files.size(targetArchivePath);
            String archiveSha = sha256File(targetArchivePath);

            BackupManifest manifest = new BackupManifest(
                    BackupModels.MANIFEST_FORMAT_VERSION,
                    backupId, appVersion, dbSchemaVersion, triggerType, createdAt,
                    dbSha, dbSize, vaultCount, totalVaultBytes, entries);
            return new CreatedArchive(targetArchivePath, archiveSize, archiveSha, manifest);
        } catch (IOException | RuntimeException ex) {
            Files.deleteIfExists(tempZip);
            throw ex;
        }
    }

    public BackupManifest readManifest(Path archivePath) throws IOException {
        try (ZipFile zip = new ZipFile(archivePath.toFile())) {
            ZipEntry entry = zip.getEntry("manifest.json");
            if (entry == null) {
                throw new DomainValidationException("Invalid backup archive", "Missing manifest.json in backup archive.");
            }
            try (InputStream is = zip.getInputStream(entry)) {
                return objectMapper.readValue(is, BackupManifest.class);
            }
        }
    }

    /**
     * Extracts and verifies EVERY file in the backup archive into an isolated staging directory
     * with strict ZIP-Slip, prefix-allowlist, file-count, byte-size, and SHA-256 verification.
     */
    public ExtractedBackup extractAndVerify(Path archivePath, Path stagingDir, List<String> errorsOut) throws IOException {
        Files.createDirectories(stagingDir);
        Path normalizedStage = stagingDir.toAbsolutePath().normalize();
        BackupManifest manifest = null;
        int fileCount = 0;
        long totalBytes = 0L;

        try (ZipFile zip = new ZipFile(archivePath.toFile())) {
            ZipEntry manifestEntry = zip.getEntry("manifest.json");
            if (manifestEntry == null) {
                errorsOut.add("Missing manifest.json in archive.");
                return null;
            }
            try (InputStream is = zip.getInputStream(manifestEntry)) {
                manifest = objectMapper.readValue(is, BackupManifest.class);
            } catch (Exception e) {
                errorsOut.add("Malformed manifest.json: " + e.getMessage());
                return null;
            }

            if (manifest.formatVersion() != BackupModels.MANIFEST_FORMAT_VERSION) {
                errorsOut.add("Unsupported backup format version: " + manifest.formatVersion());
                return null;
            }

            var en = zip.entries();
            while (en.hasMoreElements()) {
                ZipEntry entry = en.nextElement();
                String name = entry.getName().replace('\\', '/');
                if (entry.isDirectory()) continue;
                if (name.startsWith("/") || name.contains("..")) {
                    errorsOut.add("Rejected unsafe archive path (ZIP-Slip): " + name);
                    return null;
                }
                if (!name.equals("manifest.json") && !name.equals("db/dayflow.db") && !name.startsWith("vault/")) {
                    errorsOut.add("Rejected unexpected archive entry outside allowlist: " + name);
                    return null;
                }
                fileCount++;
                if (fileCount > BackupModels.MAX_RESTORE_FILES) {
                    errorsOut.add("Archive exceeds maximum allowed file count.");
                    return null;
                }
                Path dest = normalizedStage.resolve(name).normalize();
                if (!dest.startsWith(normalizedStage)) {
                    errorsOut.add("Path escapes staging root: " + name);
                    return null;
                }
                Files.createDirectories(dest.getParent());
                try (InputStream is = zip.getInputStream(entry);
                     OutputStream os = Files.newOutputStream(dest)) {
                    byte[] buf = new byte[8192];
                    int r;
                    while ((r = is.read(buf)) != -1) {
                        totalBytes += r;
                        if (totalBytes > BackupModels.MAX_RESTORE_BYTES) {
                            errorsOut.add("Archive exceeds maximum allowed uncompressed size.");
                            return null;
                        }
                        os.write(buf, 0, r);
                    }
                }
            }
        }

        // Verify every manifest entry exists and matches its SHA-256
        if (manifest.files() == null || manifest.files().isEmpty()) {
            errorsOut.add("Manifest file inventory is empty.");
            return null;
        }
        for (ManifestFileEntry mf : manifest.files()) {
            Path f = normalizedStage.resolve(mf.relativePath()).normalize();
            if (!f.startsWith(normalizedStage) || !Files.isRegularFile(f)) {
                errorsOut.add("Missing file from manifest: " + mf.relativePath());
                continue;
            }
            String actualSha = sha256File(f);
            if (!actualSha.equalsIgnoreCase(mf.sha256())) {
                errorsOut.add("Checksum mismatch for " + mf.relativePath());
            }
        }

        Path dbPath = normalizedStage.resolve("db/dayflow.db");
        if (!Files.isRegularFile(dbPath)) {
            errorsOut.add("Backup archive is missing db/dayflow.db.");
            return null;
        }
        Path vaultDir = normalizedStage.resolve("vault");
        Files.createDirectories(vaultDir);
        return new ExtractedBackup(manifest, dbPath, vaultDir);
    }

    public String sha256File(Path path) throws IOException {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            try (InputStream is = Files.newInputStream(path)) {
                byte[] buf = new byte[8192];
                int read;
                while ((read = is.read(buf)) != -1) {
                    md.update(buf, 0, read);
                }
            }
            return HexFormat.of().formatHex(md.digest());
        } catch (IOException ioe) {
            throw ioe;
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    private static void addFileToZip(ZipOutputStream zos, Path file, String entryName) throws IOException {
        zos.putNextEntry(new ZipEntry(entryName));
        Files.copy(file, zos);
        zos.closeEntry();
    }

    private static void checkCancelled(AtomicBoolean flag) {
        if (flag != null && flag.get()) {
            throw new CancellationException("Backup cancelled by user.");
        }
    }
}
