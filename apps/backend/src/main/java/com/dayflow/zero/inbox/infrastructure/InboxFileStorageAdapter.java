package com.dayflow.zero.inbox.infrastructure;

import com.dayflow.zero.common.DomainValidationException;
import com.dayflow.zero.common.ResourceNotFoundException;
import com.dayflow.zero.common.TimeAndIdConfiguration;
import com.dayflow.zero.inbox.domain.CaptureType;
import com.dayflow.zero.inbox.domain.InboxItem;
import java.io.IOException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Safe local storage for Smart Inbox originals under DAYFLOW_DATA_DIR/vault/inbox/originals/.
 * Performs magic-byte validation, SHA-256 hashing, atomic temp-file writes, 0700/0600 permissions,
 * and canonical path-traversal guards. Never exposes absolute paths in API responses.
 */
@Component
public class InboxFileStorageAdapter {

    public record ValidatedUpload(
            CaptureType captureType,
            String sanitizedFilename,
            String sha256Checksum,
            long byteSize
    ) {}

    public record StoredFile(
            String storageReference,
            Path absolutePath
    ) {}

    private final Path vaultRoot;
    private final Path originalsDir;

    public InboxFileStorageAdapter(@Value("${dayflow.data-dir}") String dataDir) {
        this.vaultRoot = Path.of(dataDir).toAbsolutePath().normalize().resolve("vault");
        this.originalsDir = vaultRoot.resolve("inbox").resolve("originals");
    }

    public ValidatedUpload validateUpload(String rawFilename, byte[] bytes) {
        if (bytes == null || bytes.length == 0) {
            throw new DomainValidationException("Empty file", "Uploaded file must not be empty.");
        }
        if (bytes.length > InboxItem.MAX_UPLOAD_BYTES) {
            throw new DomainValidationException(
                    "File too large",
                    "Uploaded file exceeds the 20 MB maximum size limit.");
        }

        CaptureType detected = detectMagicBytes(bytes);
        if (detected == null) {
            throw new DomainValidationException(
                    "Unsupported file format",
                    "Only valid PDF, PNG, and JPEG files are supported.");
        }

        String sanitized = sanitizeOriginalFilename(rawFilename, detected);
        String sha256 = sha256Hex(bytes);
        return new ValidatedUpload(detected, sanitized, sha256, bytes.length);
    }

    public StoredFile storeAtomically(CaptureType type, byte[] bytes) {
        String filename = TimeAndIdConfiguration.newEntityId() + "." + type.extension();
        String relRef = "inbox/originals/" + filename;

        try {
            ensureDirectory(vaultRoot);
            ensureDirectory(vaultRoot.resolve("inbox"));
            ensureDirectory(originalsDir);

            Path target = resolveSafePath(relRef);
            Path tmp = originalsDir.resolve("." + filename + ".tmp");
            try {
                Files.write(tmp, bytes, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
                if (FileSystems.getDefault().supportedFileAttributeViews().contains("posix")) {
                    Files.setPosixFilePermissions(tmp, PosixFilePermissions.fromString("rw-------"));
                }
                Files.move(tmp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException moveEx) {
                Files.deleteIfExists(tmp);
                throw moveEx;
            }
            return new StoredFile(relRef, target);
        } catch (IOException e) {
            throw new IllegalStateException("Failed to store inbox file atomically", e);
        }
    }

    public Path resolveForReading(String storageReference) {
        Path path = resolveSafePath(storageReference);
        if (!Files.isRegularFile(path)) {
            throw new ResourceNotFoundException("Inbox file", "content");
        }
        return path;
    }

    public byte[] readBytes(String storageReference) {
        Path path = resolveForReading(storageReference);
        try {
            return Files.readAllBytes(path);
        } catch (IOException e) {
            throw new IllegalStateException("Failed to read stored inbox file", e);
        }
    }

    public void deleteQuietly(String storageReference) {
        if (storageReference == null || storageReference.isBlank()) {
            return;
        }
        try {
            Path path = resolveSafePath(storageReference);
            Files.deleteIfExists(path);
        } catch (Exception ignored) {
            // Best-effort compensating cleanup
        }
    }

    private Path resolveSafePath(String storageReference) {
        if (storageReference == null
                || storageReference.isBlank()
                || storageReference.contains("..")
                || storageReference.startsWith("/")
                || storageReference.contains("\\")
                || !storageReference.startsWith("inbox/originals/")) {
            throw new DomainValidationException("Invalid storage reference", "Storage reference is not valid.");
        }
        Path resolved = vaultRoot.resolve(storageReference).normalize();
        if (!resolved.startsWith(originalsDir)) {
            throw new DomainValidationException("Invalid storage path", "Path escapes inbox vault boundary.");
        }
        return resolved;
    }

    private static void ensureDirectory(Path dir) throws IOException {
        Files.createDirectories(dir);
        if (FileSystems.getDefault().supportedFileAttributeViews().contains("posix")) {
            Files.setPosixFilePermissions(dir, PosixFilePermissions.fromString("rwx------"));
        }
    }

    public static CaptureType detectMagicBytes(byte[] b) {
        // PDF: %PDF-
        if (b.length >= 5
                && b[0] == '%' && b[1] == 'P' && b[2] == 'D' && b[3] == 'F' && b[4] == '-') {
            return CaptureType.PDF;
        }
        // PNG: 89 50 4E 47 0D 0A 1A 0A
        if (b.length >= 8
                && (b[0] & 0xFF) == 0x89 && b[1] == 0x50 && b[2] == 0x4E && b[3] == 0x47
                && b[4] == 0x0D && b[5] == 0x0A && b[6] == 0x1A && b[7] == 0x0A) {
            return CaptureType.PNG;
        }
        // JPEG: FF D8 FF
        if (b.length >= 3
                && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF) {
            return CaptureType.JPEG;
        }
        return null;
    }

    public static String sanitizeOriginalFilename(String raw, CaptureType type) {
        if (raw == null || raw.isBlank()) {
            return "untitled." + type.extension();
        }
        String base = raw.replace('\\', '/');
        int lastSlash = base.lastIndexOf('/');
        if (lastSlash >= 0) {
            base = base.substring(lastSlash + 1);
        }
        base = base.replaceAll("[\\p{Cntrl}]", "").trim();
        if (base.isEmpty() || base.equals(".") || base.equals("..")) {
            return "untitled." + type.extension();
        }
        if (base.length() > 180) {
            base = base.substring(0, 180);
        }
        return base;
    }

    public static String sha256Hex(byte[] bytes) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(bytes);
            StringBuilder sb = new StringBuilder(64);
            for (byte x : digest) {
                sb.append(String.format("%02x", x));
            }
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }
}
