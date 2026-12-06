package com.dayflow.zero.documents.infrastructure;

import com.dayflow.zero.common.DomainValidationException;
import com.dayflow.zero.common.ResourceNotFoundException;
import com.dayflow.zero.common.TimeAndIdConfiguration;
import com.dayflow.zero.documents.domain.DocumentModels;
import com.dayflow.zero.documents.domain.DocumentModels.SupportedFileFormat;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Locale;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Local content-addressed-style vault adapter under DAYFLOW_DATA_DIR/vault/documents/.
 * Validates actual file signatures, blocks executables/path-traversal, writes atomically
 * with 0700/0600 POSIX permissions, and never exposes absolute paths to API callers.
 */
@Component
public class DocumentVaultAdapter {

    public record ValidatedDocumentFile(
            SupportedFileFormat format,
            String sanitizedFilename,
            String sha256Checksum,
            long byteSize
    ) {}

    public record StoredDocumentBlob(
            String storageRef,
            Path absolutePath
    ) {}

    private final Path vaultRoot;
    private final Path docsVaultRoot;

    public DocumentVaultAdapter(@Value("${dayflow.data-dir}") String dataDir) {
        this.vaultRoot = Path.of(dataDir).toAbsolutePath().normalize().resolve("vault");
        this.docsVaultRoot = vaultRoot.resolve("documents");
    }

    public ValidatedDocumentFile validate(String rawFilename, byte[] bytes) {
        if (bytes == null || bytes.length == 0) {
            throw new DomainValidationException("Empty file", "Uploaded document must not be empty.");
        }
        if (bytes.length > DocumentModels.MAX_UPLOAD_BYTES) {
            throw new DomainValidationException(
                    "File too large",
                    "Document exceeds the 20 MB maximum file size limit.");
        }

        SupportedFileFormat detected = detectFileFormat(rawFilename, bytes);
        if (detected == null) {
            throw new DomainValidationException(
                    "Unsupported file format",
                    "Supported formats are PDF, PNG, JPEG, WEBP, and plain UTF-8 TXT.");
        }

        String sanitized = sanitizeDisplayFilename(rawFilename, detected);
        String sha256 = sha256Hex(bytes);
        return new ValidatedDocumentFile(detected, sanitized, sha256, bytes.length);
    }

    public StoredDocumentBlob storeAtomically(SupportedFileFormat format, String sha256, byte[] bytes) {
        String prefix = sha256.substring(0, 2);
        String filename = TimeAndIdConfiguration.newEntityId() + "." + format.extension();
        String relRef = "documents/" + prefix + "/" + filename;

        try {
            ensureDirectory(vaultRoot);
            ensureDirectory(docsVaultRoot);
            Path shardDir = docsVaultRoot.resolve(prefix);
            ensureDirectory(shardDir);

            Path target = resolveSafePath(relRef);
            Path tmp = shardDir.resolve("." + filename + ".tmp");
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
            return new StoredDocumentBlob(relRef, target);
        } catch (IOException e) {
            throw new IllegalStateException("Failed to store document blob atomically", e);
        }
    }

    public Path resolveForReading(String storageRef) {
        Path path = resolveSafePath(storageRef);
        if (!Files.isRegularFile(path)) {
            throw new ResourceNotFoundException("Document file", "content");
        }
        return path;
    }

    public byte[] readBytes(String storageRef) {
        Path path = resolveForReading(storageRef);
        try {
            return Files.readAllBytes(path);
        } catch (IOException e) {
            throw new IllegalStateException("Failed to read stored document blob", e);
        }
    }

    public void deleteQuietly(String storageRef) {
        if (storageRef == null || storageRef.isBlank()) {
            return;
        }
        try {
            Path path = resolveSafePath(storageRef);
            Files.deleteIfExists(path);
        } catch (Exception ignored) {
            // Best-effort cleanup
        }
    }

    public Path resolveSafePath(String storageRef) {
        if (storageRef == null
                || storageRef.isBlank()
                || storageRef.contains("..")
                || storageRef.startsWith("/")
                || storageRef.contains("\\")
                || !storageRef.startsWith("documents/")) {
            throw new DomainValidationException("Invalid storage reference", "Document storage reference is invalid.");
        }
        Path resolved = vaultRoot.resolve(storageRef).normalize();
        if (!resolved.startsWith(docsVaultRoot)) {
            throw new DomainValidationException("Invalid storage path", "Path escapes document vault boundary.");
        }
        return resolved;
    }

    public static SupportedFileFormat detectFileFormat(String rawFilename, byte[] b) {
        if (b == null || b.length == 0) return null;
        // PDF: %PDF-
        if (b.length >= 5 && b[0] == '%' && b[1] == 'P' && b[2] == 'D' && b[3] == 'F' && b[4] == '-') {
            return SupportedFileFormat.PDF;
        }
        // PNG: 89 50 4E 47 0D 0A 1A 0A
        if (b.length >= 8
                && (b[0] & 0xFF) == 0x89 && b[1] == 0x50 && b[2] == 0x4E && b[3] == 0x47
                && b[4] == 0x0D && b[5] == 0x0A && b[6] == 0x1A && b[7] == 0x0A) {
            return SupportedFileFormat.PNG;
        }
        // JPEG: FF D8 FF
        if (b.length >= 3 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF) {
            return SupportedFileFormat.JPEG;
        }
        // WEBP: RIFF....WEBP
        if (b.length >= 12
                && b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F'
                && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P') {
            return SupportedFileFormat.WEBP;
        }
        // Plain UTF-8 TXT only when extension is .txt (or unspecified) and content is valid non-binary UTF-8
        String lower = rawFilename != null ? rawFilename.trim().toLowerCase(Locale.ROOT) : "";
        if ((lower.endsWith(".txt") || !lower.contains(".")) && isSafePlainUtf8(b)) {
            return SupportedFileFormat.TXT;
        }
        return null;
    }

    private static boolean isSafePlainUtf8(byte[] b) {
        // Reject ELF, MZ/PE, Mach-O, ZIP, scripts with NUL bytes
        if (b.length >= 2 && b[0] == 'M' && b[1] == 'Z') return false;
        if (b.length >= 4 && b[0] == 0x7F && b[1] == 'E' && b[2] == 'L' && b[3] == 'F') return false;
        for (byte value : b) {
            if (value == 0) return false;
        }
        try {
            StandardCharsets.UTF_8
                    .newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(b));
            return true;
        } catch (CharacterCodingException e) {
            return false;
        }
    }

    public static String sanitizeDisplayFilename(String raw, SupportedFileFormat format) {
        if (raw == null || raw.isBlank()) {
            return "document." + format.extension();
        }
        String base = raw.replace('\\', '/');
        int lastSlash = base.lastIndexOf('/');
        if (lastSlash >= 0) {
            base = base.substring(lastSlash + 1);
        }
        base = base.replaceAll("[\\p{Cntrl}]", "").trim();
        if (base.isEmpty() || base.equals(".") || base.equals("..")) {
            return "document." + format.extension();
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

    private static void ensureDirectory(Path dir) throws IOException {
        Files.createDirectories(dir);
        if (FileSystems.getDefault().supportedFileAttributeViews().contains("posix")) {
            Files.setPosixFilePermissions(dir, PosixFilePermissions.fromString("rwx------"));
        }
    }
}
