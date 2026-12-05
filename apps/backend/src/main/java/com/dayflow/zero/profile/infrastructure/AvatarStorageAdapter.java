package com.dayflow.zero.profile.infrastructure;

import com.dayflow.zero.common.DomainValidationException;
import com.dayflow.zero.common.ResourceNotFoundException;
import com.dayflow.zero.common.TimeAndIdConfiguration;
import java.io.IOException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermissions;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Local-only avatar file storage inside DAYFLOW_DATA_DIR/vault/avatars/.
 * Enforces file size limit (2 MB), magic-byte image validation (PNG/JPEG/WebP),
 * generated safe filenames, and canonical path-traversal protection.
 */
@Component
public class AvatarStorageAdapter {

    public static final long MAX_AVATAR_BYTES = 2L * 1024 * 1024;

    public record StoredAvatar(String filename, String mimeType) {}

    public record AvatarPayload(byte[] bytes, String mimeType) {}

    private final Path avatarsDir;

    public AvatarStorageAdapter(@Value("${dayflow.data-dir}") String dataDir) {
        this.avatarsDir = Path.of(dataDir).toAbsolutePath().normalize().resolve("vault").resolve("avatars");
    }

    public StoredAvatar store(byte[] bytes, String declaredContentType) {
        if (bytes == null || bytes.length == 0) {
            throw new DomainValidationException("Empty avatar file", "Uploaded avatar image is empty.");
        }
        if (bytes.length > MAX_AVATAR_BYTES) {
            throw new DomainValidationException(
                    "Avatar file too large",
                    "Avatar image must be at most 2 MB.");
        }

        DetectedImage detected = detectImageFormat(bytes);
        if (detected == null) {
            throw new DomainValidationException(
                    "Unsupported avatar format",
                    "Avatar must be a valid PNG, JPEG, or WebP image.");
        }

        if (declaredContentType != null && !declaredContentType.isBlank()
                && !declaredContentType.equalsIgnoreCase("application/octet-stream")
                && !declaredContentType.equalsIgnoreCase(detected.mimeType())) {
            throw new DomainValidationException(
                    "Avatar format mismatch",
                    "Uploaded file content does not match its declared image type.");
        }

        String safeFilename = "avatar-" + TimeAndIdConfiguration.newEntityId() + "." + detected.extension();
        try {
            ensureAvatarsDirectory();
            Path target = resolveSafePath(safeFilename);
            Files.write(target, bytes, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
            if (FileSystems.getDefault().supportedFileAttributeViews().contains("posix")) {
                Files.setPosixFilePermissions(target, PosixFilePermissions.fromString("rw-------"));
            }
            return new StoredAvatar(safeFilename, detected.mimeType());
        } catch (IOException e) {
            throw new IllegalStateException("Failed to store local avatar image", e);
        }
    }

    public AvatarPayload load(String filename, String mimeType) {
        if (filename == null || filename.isBlank()) {
            throw new ResourceNotFoundException("Profile avatar", "current");
        }
        Path target = resolveSafePath(filename);
        if (!Files.isRegularFile(target)) {
            throw new ResourceNotFoundException("Profile avatar", "current");
        }
        try {
            return new AvatarPayload(Files.readAllBytes(target), mimeType != null ? mimeType : "application/octet-stream");
        } catch (IOException e) {
            throw new IllegalStateException("Failed to read local avatar image", e);
        }
    }

    public void deleteQuietly(String filename) {
        if (filename == null || filename.isBlank()) {
            return;
        }
        try {
            Path target = resolveSafePath(filename);
            Files.deleteIfExists(target);
        } catch (Exception ignored) {
            // Best-effort cleanup
        }
    }

    private void ensureAvatarsDirectory() throws IOException {
        Files.createDirectories(avatarsDir);
        if (FileSystems.getDefault().supportedFileAttributeViews().contains("posix")) {
            Files.setPosixFilePermissions(avatarsDir, PosixFilePermissions.fromString("rwx------"));
        }
    }

    private Path resolveSafePath(String filename) {
        if (!filename.matches("^[a-zA-Z0-9._-]+$") || filename.contains("..")) {
            throw new DomainValidationException("Invalid avatar filename", "Avatar filename contains unsafe characters.");
        }
        Path resolved = avatarsDir.resolve(filename).normalize();
        if (!resolved.startsWith(avatarsDir)) {
            throw new DomainValidationException("Invalid avatar path", "Avatar path escapes local vault directory.");
        }
        return resolved;
    }

    private record DetectedImage(String mimeType, String extension) {}

    private static DetectedImage detectImageFormat(byte[] b) {
        // PNG: 89 50 4E 47 0D 0A 1A 0A
        if (b.length >= 8
                && (b[0] & 0xFF) == 0x89 && b[1] == 0x50 && b[2] == 0x4E && b[3] == 0x47
                && b[4] == 0x0D && b[5] == 0x0A && b[6] == 0x1A && b[7] == 0x0A) {
            return new DetectedImage("image/png", "png");
        }
        // JPEG: FF D8 FF
        if (b.length >= 3
                && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF) {
            return new DetectedImage("image/jpeg", "jpg");
        }
        // WebP: RIFF....WEBP
        if (b.length >= 12
                && b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F'
                && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P') {
            return new DetectedImage("image/webp", "webp");
        }
        return null;
    }
}
